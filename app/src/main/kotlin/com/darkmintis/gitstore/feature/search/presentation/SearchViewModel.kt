package com.darkmintis.gitstore.feature.search.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.darkmintis.gitstore.core.data.local.db.entities.FavoriteRepo
import kotlinx.datetime.Clock as DateClock

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.darkmintis.gitstore.core.domain.repository.FavouritesRepository
import com.darkmintis.gitstore.core.domain.repository.InstalledAppsRepository
import com.darkmintis.gitstore.core.domain.repository.StarredRepository
import com.darkmintis.gitstore.core.domain.use_cases.SyncInstalledAppsUseCase
import com.darkmintis.gitstore.core.presentation.model.DiscoveryRepository
import com.darkmintis.gitstore.core.presentation.utils.ErrorMapper
import com.darkmintis.gitstore.core.presentation.utils.StringProvider
import com.darkmintis.gitstore.feature.search.domain.repository.SearchRepository

class SearchViewModel(
    private val stringProvider: StringProvider,
    private val searchRepository: SearchRepository,
    private val installedAppsRepository: InstalledAppsRepository,
    private val syncInstalledAppsUseCase: SyncInstalledAppsUseCase,
    private val favouritesRepository: FavouritesRepository,
    private val starredRepository: StarredRepository
) : ViewModel() {

    private var hasLoadedInitialData = false
    private var currentSearchJob: Job? = null
    private var currentPage = 1
    private var searchDebounceJob: Job? = null

    /** Set by the Search button. While the user is typing, only the catalog is searched. */
    private var askGitHub = false

    private val _state = MutableStateFlow(SearchState())
    val state = _state
        .onStart {
            if (!hasLoadedInitialData) {
                syncSystemState()

                observeInstalledApps()
                observeFavouriteApps()
                observeStarredRepos()

                hasLoadedInitialData = true
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SearchState()
        )

    private fun syncSystemState() {
        viewModelScope.launch {
            try {
                val result = syncInstalledAppsUseCase()
                if (result.isFailure) {
                    Logger.w { "Initial sync had issues: ${result.exceptionOrNull()?.message}" }
                }
            } catch (e: Exception) {
                Logger.e { "Initial sync failed: ${e.message}" }
            }
        }
    }

    private fun observeInstalledApps() {
        viewModelScope.launch {
            installedAppsRepository.getAllInstalledApps().collect { installedApps ->
                val installedMap = installedApps.associateBy { it.repoId }
                _state.update { current ->
                    current.copy(
                        repositories = current.repositories.map { searchRepo ->
                            val app = installedMap[searchRepo.repository.id]
                            searchRepo.copy(
                                isInstalled = app != null,
                                isUpdateAvailable = app?.isUpdateAvailable ?: false
                            )
                        }
                    )
                }
            }
        }
    }

    private fun observeFavouriteApps() {
        viewModelScope.launch {
            favouritesRepository.getAllFavorites().collect { favoriteRepos ->
                val installedMap = favoriteRepos.associateBy { it.repoId }
                _state.update { current ->
                    current.copy(
                        repositories = current.repositories.map { searchRepo ->
                            val app = installedMap[searchRepo.repository.id]
                            searchRepo.copy(
                                isFavourite = app != null
                            )
                        }
                    )
                }
            }
        }
    }

    private fun observeStarredRepos() {
        viewModelScope.launch {
            starredRepository.getAllStarred().collect { starredRepos ->
                val installedMap = starredRepos.associateBy { it.repoId }
                _state.update { current ->
                    current.copy(
                        repositories = current.repositories.map { searchRepo ->
                            val app = installedMap[searchRepo.repository.id]
                            searchRepo.copy(isStarred = app != null)
                        }
                    )
                }
            }
        }
    }

    private fun performSearch(isInitial: Boolean = false) {
        if (_state.value.query.isBlank()) {
            clearResults()
            return
        }

        if (isInitial) {
            currentSearchJob?.cancel()
            currentPage = 1
        }

        // Read now: the user may type on while this search is still starting.
        val request = _state.value
        val searchGitHub = askGitHub

        currentSearchJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = isInitial,
                    isLoadingMore = !isInitial,
                    errorMessage = null,
                    offerGitHubSearch = false,
                    repositories = if (isInitial) emptyList() else it.repositories,
                    totalCount = if (isInitial) null else it.totalCount
                )
            }

            try {
                val installedMap = installedAppsRepository
                    .getAllInstalledApps()
                    .first()
                    .associateBy { it.repoId }
                val favoritesMap = favouritesRepository
                    .getAllFavorites()
                    .first()
                    .associateBy { it.repoId }
                val starredReposMap = starredRepository
                    .getAllStarred()
                    .first()
                    .associateBy { it.repoId }

                searchRepository
                    .searchRepositories(
                        query = request.query,
                        language = request.selectedLanguage,
                        page = currentPage,
                        sortBy = request.selectedSortBy,
                        askGitHub = searchGitHub,
                        scope = request.selectedScope,
                    )
                    .collect { paginatedRepos ->
                        currentPage = paginatedRepos.nextPageIndex

                        val newReposWithStatus = paginatedRepos.repos.map { repo ->
                            val app = installedMap[repo.id]
                            val favourite = favoritesMap[repo.id]
                            val starred = starredReposMap[repo.id]

                            DiscoveryRepository(
                                isInstalled = app != null,
                                isFavourite = favourite != null,
                                isStarred = starred != null,
                                isUpdateAvailable = app?.isUpdateAvailable ?: false,
                                repository = repo
                            )
                        }

                        _state.update { currentState ->
                            val mergedMap = LinkedHashMap<Long, DiscoveryRepository>()

                            currentState.repositories.forEach { r ->
                                mergedMap[r.repository.id] = r
                            }

                            newReposWithStatus.forEach { r ->
                                val existing = mergedMap[r.repository.id]
                                if (existing == null) {
                                    mergedMap[r.repository.id] = r
                                } else {
                                    mergedMap[r.repository.id] = existing.copy(
                                        isInstalled = r.isInstalled,
                                        isUpdateAvailable = r.isUpdateAvailable,
                                        isFavourite = r.isFavourite,
                                        isStarred = r.isStarred,
                                        repository = r.repository
                                    )
                                }
                            }

                            val allRepos = mergedMap.values.toList()
                            val catalogMiss = !searchGitHub && allRepos.isEmpty()

                            currentState.copy(
                                repositories = allRepos,
                                hasMorePages = paginatedRepos.hasMore,
                                totalCount = allRepos.size.takeUnless { catalogMiss },
                                offerGitHubSearch = catalogMiss,
                                errorMessage = null
                            )
                        }
                    }

                _state.update {
                    it.copy(isLoading = false, isLoadingMore = false)
                }
            } catch (e: CancellationException) {
                Logger.d { "Search cancelled (expected): ${e.message}" }
                throw e
            } catch (e: Exception) {
                Logger.e { "Search failed: ${e.message}" }
                _state.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = ErrorMapper.message(e, stringProvider)
                    )
                }
            }
        }
    }

    private fun clearResults() {
        currentSearchJob?.cancel()
        _state.update {
            it.copy(
                repositories = emptyList(),
                isLoading = false,
                isLoadingMore = false,
                errorMessage = null,
                totalCount = null,
                offerGitHubSearch = false
            )
        }
    }

    fun onAction(action: SearchAction) {
        when (action) {
            is SearchAction.OnLanguageSelected -> {
                if (_state.value.selectedLanguage != action.language) {
                    _state.update {
                        it.copy(
                            selectedLanguage = action.language,
                            isLanguageSheetVisible = false
                        )
                    }
                    currentPage = 1
                    searchDebounceJob?.cancel()
                    performSearch(isInitial = true)
                }
            }


            is SearchAction.OnSearchChange -> {
                if (action.query == _state.value.query) return

                askGitHub = false
                _state.update { it.copy(query = action.query) }

                searchDebounceJob?.cancel()

                if (action.query.isBlank()) {
                    clearResults()
                } else {
                    searchDebounceJob = viewModelScope.launch {
                        try {
                            delay(500)
                            currentPage = 1
                            performSearch(isInitial = true)
                        } catch (_: CancellationException) {
                            Logger.d { "Debounce cancelled (expected)" }
                        }
                    }
                }
            }

            SearchAction.OnToggleLanguageSheetVisibility -> {
                _state.update {
                    it.copy(isLanguageSheetVisible = !it.isLanguageSheetVisible)
                }
            }

            SearchAction.OnSearchImeClick -> {
                askGitHub = true
                searchDebounceJob?.cancel()
                currentPage = 1
                performSearch(isInitial = true)
            }

            is SearchAction.OnSortBySelected -> {
                if (_state.value.selectedSortBy != action.sortBy) {
                    _state.update {
                        it.copy(
                            selectedSortBy = action.sortBy,
                            isSortSheetVisible = false
                        )
                    }
                    currentPage = 1
                    searchDebounceJob?.cancel()
                    performSearch(isInitial = true)
                }
            }

            is SearchAction.OnScopeSelected -> {
                if (_state.value.selectedScope != action.scope) {
                    _state.update {
                        it.copy(
                            selectedScope = action.scope,
                            isScopeSheetVisible = false
                        )
                    }
                    currentPage = 1
                    searchDebounceJob?.cancel()
                    performSearch(isInitial = true)
                }
            }

            SearchAction.OnToggleScopeSheetVisibility -> {
                _state.update {
                    it.copy(isScopeSheetVisible = !it.isScopeSheetVisible)
                }
            }

            SearchAction.OnToggleSortSheetVisibility -> {
                _state.update {
                    it.copy(isSortSheetVisible = !it.isSortSheetVisible)
                }
            }

            SearchAction.LoadMore -> {
                if (!_state.value.isLoadingMore && _state.value.hasMorePages) {
                    performSearch(isInitial = false)
                }
            }

            SearchAction.Retry -> {
                askGitHub = true
                currentPage = 1
                searchDebounceJob?.cancel()
                performSearch(isInitial = true)
            }
            is SearchAction.OnRepositoryClick -> {
                /* Handled in composable */
            }

            SearchAction.OnNavigateBackClick -> {
                /* Handled in composable */
            }

            is SearchAction.OnRepositoryDeveloperClick -> {
                /* Handled in composable */
            }

            is SearchAction.OnToggleFavorite -> {
                viewModelScope.launch {
                    try {
                        val repo = action.repository

                        val favoriteRepo = FavoriteRepo(
                            repoId = repo.id,
                            repoName = repo.name,
                            repoOwner = repo.owner.login,
                            repoOwnerAvatarUrl = repo.owner.avatarUrl,
                            repoDescription = repo.description,
                            primaryLanguage = repo.language,
                            repoUrl = repo.htmlUrl,
                            latestVersion = null,
                            latestReleaseUrl = null,
                            addedAt = DateClock.System.now().toEpochMilliseconds(),
                            lastSyncedAt = DateClock.System.now().toEpochMilliseconds()
                        )

                        favouritesRepository.toggleFavorite(favoriteRepo)
                    } catch (t: CancellationException) {
                        throw t
                    } catch (t: Throwable) {
                        Logger.e { "Failed to toggle favorite: ${t.message}" }
                    }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        currentSearchJob?.cancel()
        searchDebounceJob?.cancel()
    }
}





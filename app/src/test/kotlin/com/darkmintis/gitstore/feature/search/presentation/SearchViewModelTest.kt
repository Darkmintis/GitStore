package com.darkmintis.gitstore.feature.search.presentation

import app.cash.turbine.test
import com.darkmintis.gitstore.R
import com.darkmintis.gitstore.feature.home.domain.model.PaginatedRepos
import com.darkmintis.gitstore.feature.search.domain.model.ProgrammingLanguage
import com.darkmintis.gitstore.feature.search.domain.model.SearchScope
import com.darkmintis.gitstore.feature.search.domain.model.SortBy
import com.darkmintis.gitstore.testing.FakeFavouritesRepository
import com.darkmintis.gitstore.testing.FakeInstalledAppsRepository
import com.darkmintis.gitstore.testing.FakeSearchRepository
import com.darkmintis.gitstore.testing.FakeStarredRepository
import com.darkmintis.gitstore.testing.FakeStringProvider
import com.darkmintis.gitstore.testing.MainDispatcherTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest : MainDispatcherTest() {

    private fun createViewModel(
        searchRepository: FakeSearchRepository = FakeSearchRepository()
    ): SearchViewModel {
        val installed = FakeInstalledAppsRepository()
        return SearchViewModel(
            stringProvider = FakeStringProvider(
                mapOf(
                    R.string.no_repositories_found to "No repositories found",
                    R.string.search_failed to "Search failed"
                )
            ),
            searchRepository = searchRepository,
            installedAppsRepository = installed,
            syncInstalledAppsUseCase = syncInstalledAppsUseCase(installedAppsRepository = installed),
            favouritesRepository = FakeFavouritesRepository(),
            starredRepository = FakeStarredRepository()
        )
    }

    @Test
    fun `blank query clears results without searching`() = runViewModelTest {
        val searchRepository = FakeSearchRepository()
        val viewModel = createViewModel(searchRepository)

        viewModel.state.test {
            awaitItem()
            viewModel.onAction(SearchAction.OnSearchChange("git"))
            viewModel.onAction(SearchAction.OnSearchChange(""))

            var cleared = false
            for (i in 0 until 10) {
                val state = awaitItem()
                if (state.query.isEmpty() && state.repositories.isEmpty()) {
                    cleared = true
                    break
                }
            }
            assertTrue(cleared)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `empty search results keep errorMessage null for the empty state`() = runViewModelTest {
        val searchRepository = FakeSearchRepository().apply {
            results = PaginatedRepos(
                repos = emptyList(),
                hasMore = false,
                nextPageIndex = 2,
                totalCount = 0
            )
        }
        val viewModel = createViewModel(searchRepository)

        viewModel.state.test {
            awaitItem()
            viewModel.onAction(SearchAction.OnSearchChange("missing"))
            viewModel.onAction(SearchAction.OnSearchImeClick)

            var found = false
            for (i in 0 until 15) {
                val state = awaitItem()
                if (!state.isLoading && state.errorMessage == null) {
                    found = true
                    assertTrue(state.repositories.isEmpty())
                    break
                }
            }
            assertTrue(found)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `typing searches the catalog only and then offers GitHub`() = runViewModelTest {
        val searchRepository = FakeSearchRepository()
        val viewModel = createViewModel(searchRepository)
        backgroundScope.launch { viewModel.state.collect {} }

        viewModel.onAction(SearchAction.OnSearchChange("teerm"))
        advanceUntilIdle()

        assertEquals(false, searchRepository.lastAskGitHub)
        assertTrue(viewModel.state.value.offerGitHubSearch)
        assertNull(viewModel.state.value.totalCount)

        viewModel.onAction(SearchAction.OnSearchImeClick)
        advanceUntilIdle()

        assertEquals(true, searchRepository.lastAskGitHub)
        assertFalse(viewModel.state.value.offerGitHubSearch)
        assertEquals(0, viewModel.state.value.totalCount)

        viewModel.onAction(SearchAction.OnSearchChange("teer"))
        advanceUntilIdle()

        assertEquals(false, searchRepository.lastAskGitHub)
    }

    @Test
    fun `clearing the query removes the result count and the GitHub offer`() = runViewModelTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }

        viewModel.onAction(SearchAction.OnSearchChange("teerm"))
        advanceUntilIdle()
        viewModel.onAction(SearchAction.OnSearchChange(""))
        advanceUntilIdle()

        assertFalse(viewModel.state.value.offerGitHubSearch)
        assertNull(viewModel.state.value.totalCount)
    }

    @Test
    fun `changing the scope searches again without asking GitHub`() = runViewModelTest {
        val searchRepository = FakeSearchRepository()
        val viewModel = createViewModel(searchRepository)
        backgroundScope.launch { viewModel.state.collect {} }

        viewModel.onAction(SearchAction.OnSearchChange("termux"))
        advanceUntilIdle()
        assertEquals(SearchScope.All, searchRepository.lastScope)

        viewModel.onAction(SearchAction.OnScopeSelected(SearchScope.Name))
        advanceUntilIdle()

        assertEquals(SearchScope.Name, searchRepository.lastScope)
        assertEquals(false, searchRepository.lastAskGitHub)
        assertEquals(2, searchRepository.searchCount)
    }

    @Test
    fun `picking a filter closes its sheet, also when it was already selected`() = runViewModelTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }

        fun pick(open: SearchAction, choice: SearchAction) {
            viewModel.onAction(open)
            viewModel.onAction(choice)
            val state = viewModel.state.value
            assertFalse(
                state.isScopeSheetVisible || state.isSortSheetVisible || state.isLanguageSheetVisible,
                "sheet still open after $choice",
            )
        }

        repeat(2) {
            pick(SearchAction.OnToggleScopeSheetVisibility, SearchAction.OnScopeSelected(SearchScope.Name))
            pick(SearchAction.OnToggleSortSheetVisibility, SearchAction.OnSortBySelected(SortBy.MostStars))
            pick(
                SearchAction.OnToggleLanguageSheetVisibility,
                SearchAction.OnLanguageSelected(ProgrammingLanguage.Kotlin),
            )
        }
    }

    @Test
    fun `changing sort triggers a new search`() = runViewModelTest {
        val searchRepository = FakeSearchRepository().apply {
            results = PaginatedRepos(
                repos = listOf(FakeSearchRepository.sampleRepo()),
                hasMore = false,
                nextPageIndex = 2,
                totalCount = 1
            )
        }
        val viewModel = createViewModel(searchRepository)

        viewModel.state.test {
            awaitItem()
            viewModel.onAction(SearchAction.OnSearchChange("gitstore"))
            viewModel.onAction(SearchAction.OnSearchImeClick)

            var firstSearchFinished = false
            for (i in 0 until 20) {
                val state = awaitItem()
                if (!state.isLoading) {
                    firstSearchFinished = true
                    break
                }
            }
            assertTrue(firstSearchFinished)
            val searchesAfterQuery = searchRepository.searchCount

            viewModel.onAction(SearchAction.OnSortBySelected(SortBy.MostStars))

            var sawExpected = false
            for (i in 0 until 20) {
                val state = awaitItem()
                if (state.selectedSortBy == SortBy.MostStars && !state.isLoading) {
                    sawExpected = true
                    break
                }
            }
            assertTrue(sawExpected)
            assertTrue(searchRepository.searchCount > searchesAfterQuery)
            cancelAndIgnoreRemainingEvents()
        }
    }
}

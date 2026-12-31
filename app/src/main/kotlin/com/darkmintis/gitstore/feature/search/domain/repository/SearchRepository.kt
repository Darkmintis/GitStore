package com.darkmintis.gitstore.feature.search.domain.repository

import kotlinx.coroutines.flow.Flow
import com.darkmintis.gitstore.feature.home.domain.model.PaginatedRepos
import com.darkmintis.gitstore.feature.search.domain.model.ProgrammingLanguage
import com.darkmintis.gitstore.feature.search.domain.model.SearchScope
import com.darkmintis.gitstore.feature.search.domain.model.SortBy

interface SearchRepository {
    /**
     * Searches the app catalog first, which costs no API calls.
     *
     * @param askGitHub search GitHub when the catalog has nothing. Off while the user is typing,
     * so that half-typed words do not use up the rate limit.
     */
    fun searchRepositories(
        query: String,
        language: ProgrammingLanguage,
        page: Int,
        sortBy: SortBy = SortBy.BestMatch,
        askGitHub: Boolean = true,
        scope: SearchScope = SearchScope.All,
    ): Flow<PaginatedRepos>
}

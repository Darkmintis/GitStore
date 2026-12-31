package com.darkmintis.gitstore.feature.search.data.repository

import com.darkmintis.gitstore.app.app_state.AppStateManager
import com.darkmintis.gitstore.core.data.data_source.TokenDataSource
import com.darkmintis.gitstore.core.domain.model.DeviceTokenSuccess
import com.darkmintis.gitstore.feature.home.data.data_source.CachedGithubOwner
import com.darkmintis.gitstore.feature.home.data.data_source.CachedGithubRepoSummary
import com.darkmintis.gitstore.feature.home.data.data_source.SnapshotSource
import com.darkmintis.gitstore.feature.home.data.data_source.TrendingResult
import com.darkmintis.gitstore.feature.search.domain.model.ProgrammingLanguage
import com.darkmintis.gitstore.feature.search.domain.model.SortBy
import com.darkmintis.gitstore.network.RateLimitHandler
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchCatalogLoadingTest {

    private val catalogRepo = CachedGithubRepoSummary(
        id = 1,
        name = "termux-app",
        fullName = "termux/termux-app",
        owner = CachedGithubOwner("termux", ""),
        description = "Terminal",
        defaultBranch = "master",
        htmlUrl = "https://github.com/termux/termux-app",
        stargazersCount = 1,
        forksCount = 1,
        language = "Java",
        topics = emptyList(),
        releasesUrl = "",
        updatedAt = "",
    )
    private val downloaded = TrendingResult(repos = listOf(catalogRepo), lastUpdated = "now")

    private class FakeSource(
        private val saved: TrendingResult? = null,
        private val download: suspend (attempt: Int) -> TrendingResult,
    ) : SnapshotSource {
        val downloads = AtomicInteger()
        override suspend fun loadCached() = saved
        override fun isFresh(cached: TrendingResult) = cached.lastUpdated == "now"
        override suspend fun refresh() = download(downloads.incrementAndGet())
    }

    private object SignedOut : TokenDataSource {
        override val tokenFlow = MutableStateFlow<DeviceTokenSuccess?>(null)
        override suspend fun save(token: DeviceTokenSuccess) = Unit
        override suspend fun reloadFromStore(): DeviceTokenSuccess? = null
        override suspend fun clear() = Unit
        override fun current(): DeviceTokenSuccess? = null
    }

    private var now = 0L

    /** No network: [respond] returns a JSON body for a path, or null to fail like being offline. */
    private fun repository(source: SnapshotSource, respond: (path: String) -> String? = { null }) =
        SearchRepositoryImpl(
            githubNetworkClient = HttpClient(OkHttp) {
                install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
                engine {
                    addInterceptor { chain ->
                        val body = respond(chain.request().url.encodedPath) ?: throw IOException("offline")
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "application/json")
                            .body(body.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                }
            },
            appStateManager = AppStateManager(RateLimitHandler(), SignedOut),
            catalogSource = source,
            clock = { now },
        )

    private suspend fun SearchRepositoryImpl.search(
        query: String,
        page: Int = 1,
        askGitHub: Boolean = true,
    ) =
        runCatching {
            searchRepositories(query, ProgrammingLanguage.All, page, SortBy.BestMatch, askGitHub = askGitHub).toList()
        }.getOrDefault(emptyList()).flatMap { it.repos }.map { it.fullName }

    @Test
    fun `typing on does not abandon the catalog download`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val source = FakeSource {
            started.complete(Unit)
            finish.await()
            downloaded
        }
        val repository = repository(source)

        withTimeout(10_000) {
            val firstKeystroke = launch { repository.search("term") }
            started.await()
            firstKeystroke.cancelAndJoin()
            finish.complete(Unit)

            assertEquals(listOf("termux/termux-app"), repository.search("termux"))
        }
        assertEquals(1, source.downloads.get())
    }

    @Test
    fun `a failed download is retried within a minute when nothing is saved`() = runBlocking {
        val source = FakeSource { attempt -> if (attempt == 1) TrendingResult() else downloaded }
        val repository = repository(source)

        repository.search("termux")
        repository.search("termux")
        assertEquals(1, source.downloads.get(), "not on every keystroke")
        now += 60_000

        assertEquals(listOf("termux/termux-app"), repository.search("termux"))
    }

    @Test
    fun `a stale saved catalog is used and not downloaded again within the hour`() = runBlocking {
        val source = FakeSource(saved = downloaded.copy(lastUpdated = "yesterday")) { TrendingResult() }
        val repository = repository(source)

        assertEquals(listOf("termux/termux-app"), repository.search("termux"))
        assertEquals(listOf("termux/termux-app"), repository.search("termux"))
        assertEquals(1, source.downloads.get())
    }

    @Test
    fun `GitHub is only asked when allowed to and the catalog has nothing`() = runBlocking {
        val apiCalls = AtomicInteger()
        val repository = repository(FakeSource(saved = downloaded) { downloaded }) {
            apiCalls.incrementAndGet()
            """{"total_count":0,"items":[]}"""
        }

        assertEquals(emptyList(), repository.search("teerm", askGitHub = false))
        assertEquals(listOf("termux/termux-app"), repository.search("termux"))
        assertEquals(0, apiCalls.get())

        repository.search("teerm")
        assertEquals(1, apiCalls.get())
    }

    @Test
    fun `later pages of a live search also check only a few repos`() = runBlocking {
        val releaseChecks = AtomicInteger()
        val items = (1..100).joinToString(",") { id ->
            """{"id":$id,"name":"app$id","full_name":"o/app$id","default_branch":"main",
                "owner":{"id":1,"login":"o","avatar_url":"","html_url":""},"html_url":"",
                "stargazers_count":1,"forks_count":0,"releases_url":"","updated_at":""}"""
        }
        val repository = repository(FakeSource { TrendingResult() }) { path ->
            if (path == "/search/repositories") {
                """{"total_count":500,"items":[$items]}"""
            } else {
                releaseChecks.incrementAndGet()
                """[{"assets":[{"name":"app.apk"}]}]"""
            }
        }

        assertTrue(repository.search("app", page = 2).isNotEmpty())
        assertEquals(20, releaseChecks.get())
    }
}

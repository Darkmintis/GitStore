package com.darkmintis.gitstore.feature.home.data.data_source

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.hours
import com.darkmintis.gitstore.core.domain.model.GithubRepoSummary
import com.darkmintis.gitstore.core.domain.model.GithubUser
import com.darkmintis.gitstore.core.presentation.utils.GitStoreLinks

/**
 * On-disk name for the offline copy of the trending list. Lives in the app's cacheDir so the
 * OS can reclaim it under storage pressure without losing any authoritative data.
 */
const val TRENDING_CACHE_FILE_NAME = "trending_apps.json"

/**
 * The seed list is regenerated daily, so a snapshot older than this is no longer a meaningful
 * fallback. Serving it would present stale content as if it were current.
 */
private val MAX_CACHE_AGE = 48.hours

/**
 * A saved snapshot is only useful while it is recent enough to still reflect the daily list.
 * Missing, blank, or malformed timestamps are treated as stale rather than trusted.
 */
internal fun isSnapshotFresh(
    lastUpdated: String,
    now: Instant = Clock.System.now()
): Boolean {
    val updated = runCatching { Instant.parse(lastUpdated) }.getOrNull() ?: return false
    return (now - updated) <= MAX_CACHE_AGE
}

/** A GitStore-data list with a copy on disk. An interface so tests can stand in for the CDN. */
interface SnapshotSource {
    suspend fun loadCached(): TrendingResult?
    fun isFresh(cached: TrendingResult): Boolean
    suspend fun refresh(): TrendingResult
}

/**
 * Serves the daily discovered trending list from jsDelivr and keeps a disk copy so the
 * Trending tab still renders when the device is offline.
 *
 * Network is tried first so users always see today's list; the disk copy is only used as a
 * fallback. That keeps it simple and guarantees freshness while still avoiding a dead screen.
 */
class CachedTrendingDataSource(
    private val cacheFile: File,
    /** GitStore-data folder to read: trending, new, popular or catalog. */
    folder: String = "trending",
) : SnapshotSource {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val httpClient = HttpClient {
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 15_000
        }

        install(HttpRequestRetry) {
            maxRetries = 2
            retryOnServerErrors(maxRetries = 2)
            exponentialDelay()
        }

        expectSuccess = false
    }

    /**
     * jsDelivr, not raw.githubusercontent.com: edge-cached across multiple CDNs with proper
     * cache headers, so the Trending seed list loads fast everywhere instead of depending on
     * GitHub's plain file server.
     *
     * `@main` is deliberate: tags/SHAs are cached immutably and would freeze users on day-one
     * data. jsDelivr caches branch refs for ~12h, so the daily workflow purges the files
     * right after pushing (see GitStore-data auto-discovery.yml).
     *
     * v1.5 reads [GitStoreLinks.DATA_CDN_TRENDING] first; legacy app-repo JSON is only a
     * bootstrap fallback if the data repo is empty/unreachable (see TODO.md).
     */
    private val primaryBaseUrl = "${GitStoreLinks.DATA_CDN_BASE}/$folder"
    // Only trending ever existed in the legacy app-repo path.
    private val legacyBaseUrl = GitStoreLinks.LEGACY_CDN_TRENDING.takeIf { folder == "trending" }

    suspend fun loadTrending(): TrendingResult = withContext(Dispatchers.IO) {
        val fetched = fetchFromNetwork()

        if (fetched != null && fetched.repos.isNotEmpty()) {
            Logger.d { "✓ Loaded ${fetched.repos.size} trending repos from jsDelivr (updated ${fetched.lastUpdated})" }
            writeCache(fetched)
            return@withContext fetched
        }

        val cached = readCache()
        if (cached != null) {
            Logger.d { "↩ Serving ${cached.repos.size} trending repos from disk cache (updated ${cached.lastUpdated})" }
            return@withContext cached
        }

        Logger.d {
            if (fetched?.isOffline == true) {
                "No trending cache available and the device appears to be offline"
            } else {
                "No trending data available"
            }
        }

        TrendingResult(isOffline = fetched?.isOffline == true)
    }

    /** Disk-only read, no network: lets the UI paint the saved list immediately. */
    override suspend fun loadCached(): TrendingResult? = withContext(Dispatchers.IO) { readCache() }

    /** True while the saved snapshot is recent enough that a refresh can wait. */
    override fun isFresh(cached: TrendingResult): Boolean {
        val updated = cached.lastUpdated
            ?.let { runCatching { Instant.parse(it) }.getOrNull() }
            ?: return false
        // Data is regenerated at 00:00 UTC, so a snapshot stays current until the next midnight.
        val utc = TimeZone.UTC
        return updated.toLocalDateTime(utc).date == Clock.System.now().toLocalDateTime(utc).date
    }

    /** Network refresh; persists the fresh snapshot on success. */
    override suspend fun refresh(): TrendingResult = withContext(Dispatchers.IO) {
        val fetched = fetchFromNetwork()
        if (fetched != null && fetched.repos.isNotEmpty()) {
            writeCache(fetched)
            return@withContext fetched
        }
        fetched ?: TrendingResult()
    }

    private suspend fun fetchFromNetwork(): TrendingResult? {
        val primary = fetchTrendingJson("$primaryBaseUrl/apps.json")
        if (primary != null && primary.repos.isNotEmpty()) return primary

        // Data repo not published yet / CDN lag — old path still updated for ≤1.4.x clients.
        if (legacyBaseUrl != null && primary?.isOffline != true) {
            Logger.d { "Primary trending CDN miss; trying legacy app-repo JSON" }
            val legacy = fetchTrendingJson("$legacyBaseUrl/apps.json")
            if (legacy != null && legacy.repos.isNotEmpty()) return legacy
            if (legacy?.isOffline == true) return legacy
        }

        return primary
    }

    private suspend fun fetchTrendingJson(url: String): TrendingResult? {
        return try {
            val response: HttpResponse = httpClient.get(url)

            if (response.status.isSuccess()) {
                val responseText = response.bodyAsText()
                val cachedData = json.decodeFromString<CachedRepoResponse>(responseText)

                if (cachedData.repositories.isEmpty()) {
                    null
                } else {
                    TrendingResult(
                        repos = cachedData.repositories,
                        lastUpdated = cachedData.lastUpdated
                    )
                }
            } else if (response.status.value == 404) {
                Logger.w { "⚠️ Trending JSON not found (404) at $url" }
                null
            } else {
                Logger.e { "❌ Failed to fetch trending repos: HTTP ${response.status.value} ($url)" }
                null
            }
        } catch (e: HttpRequestTimeoutException) {
            // Must stay above IOException: HttpRequestTimeoutException extends it.
            Logger.e { "⏱️ Timeout fetching trending repos: ${e.message}" }
            null
        } catch (e: SerializationException) {
            Logger.e { "🔧 Trending JSON parsing error: ${e.message}" }
            null
        } catch (e: IOException) {
            Logger.e { "📡 Trending fetch failed (${e::class.simpleName}): ${e.message}" }
            TrendingResult(isOffline = isOfflineCause(e))
        } catch (e: Exception) {
            Logger.e { "💥 Error fetching trending repos: ${e::class.simpleName}: ${e.message}" }
            null
        }
    }

    private fun readCache(): TrendingResult? {
        val text = runCatching {
            if (cacheFile.exists()) cacheFile.readText() else null
        }.getOrNull() ?: return null

        val cached = runCatching {
            json.decodeFromString<CachedRepoResponse>(text)
        }.getOrNull()
            ?.takeIf { it.repositories.isNotEmpty() }
            ?: return null

        if (!isSnapshotFresh(cached.lastUpdated)) {
            Logger.d {
                "Discarding stale trending cache (last updated ${
                    cached.lastUpdated.ifBlank { "unknown" }
                })"
            }
            return null
        }

        return TrendingResult(
            repos = cached.repositories,
            lastUpdated = cached.lastUpdated,
            isFromDiskCache = true
        )
    }

    private fun writeCache(result: TrendingResult) {
        runCatching {
            val payload = CachedRepoResponse(
                // Stamp the write time when the payload itself has no usable timestamp so the
                // entry is not immediately considered stale on the next launch.
                lastUpdated = result.lastUpdated?.takeIf { it.isNotBlank() }
                    ?: Clock.System.now().toString(),
                totalCount = result.repos.size,
                repositories = result.repos
            )
            cacheFile.parentFile?.mkdirs()
            cacheFile.writeText(json.encodeToString(payload))
        }.onFailure { Logger.w { "Could not persist trending cache: ${it.message}" } }
    }

    /**
     * Clean up resources when done
     */
    fun close() {
        httpClient.close()
    }
}

/**
 * Outcome of loading the trending seed list. `isOffline` distinguishes "no connection" from
 * "the file is missing or malformed" so the UI can show the right message.
 */
data class TrendingResult(
    val repos: List<CachedGithubRepoSummary> = emptyList(),
    val lastUpdated: String? = null,
    val isOffline: Boolean = false,
    val isFromDiskCache: Boolean = false,
) {
    val hasData: Boolean get() = repos.isNotEmpty()
}

/**
 * Only treat failures that genuinely mean "nothing is reachable" as offline. A plain
 * IOException can also be a slow-but-alive server, where an offline message would be wrong.
 */
private fun isOfflineCause(error: Throwable): Boolean {
    var current: Throwable? = error
    var depth = 0

    while (current != null && depth < 5) {
        if (current is UnknownHostException ||
            current is ConnectException ||
            current is NoRouteToHostException ||
            current is PortUnreachableException
        ) {
            return true
        }
        current = current.cause
        depth++
    }

    return false
}

/**
 * Cached repository data (Android apps)
 */
@Serializable
data class CachedRepoResponse(
    val lastUpdated: String,
    val totalCount: Int,
    val repositories: List<CachedGithubRepoSummary>
)

/**
 * Simplified repo summary for cached data
 * Only includes the fields present in the cached JSON files
 */
@Serializable
data class CachedGithubRepoSummary(
    val id: Long,
    val name: String,
    val fullName: String,
    val owner: CachedGithubOwner,
    val description: String?,
    val defaultBranch: String,
    val htmlUrl: String,
    val stargazersCount: Int,
    val forksCount: Int,
    val language: String?,
    val topics: List<String>?,
    val releasesUrl: String,
    val updatedAt: String
)

/**
 * Simplified owner data for cached repos
 * Only includes login and avatarUrl (not id and htmlUrl)
 */
@Serializable
data class CachedGithubOwner(
    val login: String,
    val avatarUrl: String
)

/**
 * Extension to convert cached summary to full GithubRepoSummary
 */
fun CachedGithubRepoSummary.toGithubRepoSummary(): GithubRepoSummary {
    return GithubRepoSummary(
        id = id,
        name = name,
        fullName = fullName,
        owner = GithubUser(
            id = 0,
            login = owner.login,
            avatarUrl = owner.avatarUrl,
            htmlUrl = "https://github.com/${owner.login}"
        ),
        description = description,
        defaultBranch = defaultBranch,
        htmlUrl = htmlUrl,
        stargazersCount = stargazersCount,
        forksCount = forksCount,
        language = language,
        topics = topics,
        releasesUrl = releasesUrl,
        updatedAt = updatedAt
    )
}


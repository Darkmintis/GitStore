package com.darkmintis.gitstore.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class GitStoreRelease(
    val versionTag: String,
    val downloadUrl: String,
)

/** Shared GitStore self-update check (Settings + cold-start dialog). */
object GitStoreSelfUpdate {
    private const val RELEASES_URL = "https://github.com/Darkmintis/GitStore/releases"

    /**
     * Reads the newest version from where the "latest release" page redirects to. The REST API
     * allows 60 anonymous requests an hour per network, and once those were used up the check
     * failed silently and no update was offered.
     */
    suspend fun fetchLatest(): GitStoreRelease? = withContext(Dispatchers.IO) {
        runCatching {
            val connection =
                (URL("$RELEASES_URL/latest").openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    instanceFollowRedirects = false
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("User-Agent", "GitStore-Android")
                }
            releaseFromRedirect(connection.getHeaderField("Location"))
        }.getOrNull()
    }

    /** `…/releases/tag/v1.5.0` gives that version and its APK, named as release.yml names it. */
    internal fun releaseFromRedirect(location: String?): GitStoreRelease? {
        val tag = location?.substringAfter("/releases/tag/", "").orEmpty()
        if (tag.isBlank()) return null
        return GitStoreRelease(
            versionTag = tag,
            downloadUrl = "$RELEASES_URL/download/$tag/GitStore-$tag.apk",
        )
    }

    fun compareVersions(remote: String, local: String): Int {
        val remoteParts = versionParts(remote)
        val localParts = versionParts(local)
        val maxSize = maxOf(remoteParts.size, localParts.size)

        for (i in 0 until maxSize) {
            val remotePart = remoteParts.getOrElse(i) { 0 }
            val localPart = localParts.getOrElse(i) { 0 }
            if (remotePart != localPart) return remotePart.compareTo(localPart)
        }
        return 0
    }

    private fun versionParts(version: String): List<Int> =
        Regex("\\d+")
            .findAll(version)
            .map { it.value.toIntOrNull() ?: 0 }
            .toList()
}

package com.darkmintis.gitstore.feature.search.data.repository.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GithubReleaseNetworkModel(
    @SerialName("draft") val draft: Boolean? = null,
    @SerialName("prerelease") val prerelease: Boolean? = null,
    @SerialName("assets") val assets: List<AssetNetworkModel>
)


/** True when any published (non-draft) release ships an APK. Prereleases count. */
internal fun List<GithubReleaseNetworkModel>.hasPublishedApk(): Boolean = any { release ->
    release.draft != true && release.assets.any { it.name.endsWith(".apk", ignoreCase = true) }
}

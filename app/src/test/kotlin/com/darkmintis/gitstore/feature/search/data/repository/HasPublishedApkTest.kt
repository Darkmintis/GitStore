package com.darkmintis.gitstore.feature.search.data.repository

import com.darkmintis.gitstore.feature.search.data.repository.dto.AssetNetworkModel
import com.darkmintis.gitstore.feature.search.data.repository.dto.GithubReleaseNetworkModel
import com.darkmintis.gitstore.feature.search.data.repository.dto.hasPublishedApk
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HasPublishedApkTest {
    private fun release(vararg assets: String, draft: Boolean? = false, prerelease: Boolean = false) =
        GithubReleaseNetworkModel(
            draft = draft,
            prerelease = prerelease,
            assets = assets.map { AssetNetworkModel(it) },
        )

    @Test
    fun `stable and prerelease APKs both count`() {
        assertTrue(listOf(release("app.apk")).hasPublishedApk())
        assertTrue(listOf(release("App.APK", prerelease = true)).hasPublishedApk())
        assertTrue(listOf(release("notes.txt"), release("app.apk")).hasPublishedApk())
    }

    @Test
    fun `drafts and releases without an APK do not count`() {
        assertFalse(listOf(release("app.apk", draft = true)).hasPublishedApk())
        assertFalse(listOf(release("app.aab", "source.zip")).hasPublishedApk())
        assertFalse(emptyList<GithubReleaseNetworkModel>().hasPublishedApk())
    }
}

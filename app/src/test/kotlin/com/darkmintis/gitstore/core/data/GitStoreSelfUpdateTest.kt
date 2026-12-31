package com.darkmintis.gitstore.core.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GitStoreSelfUpdateTest {
    private val releases = "https://github.com/Darkmintis/GitStore/releases"

    @Test
    fun releaseFromRedirect_readsTheTagAndApkAddress() {
        val release = GitStoreSelfUpdate.releaseFromRedirect("$releases/tag/v1.5.0")

        assertEquals("v1.5.0", release?.versionTag)
        assertEquals("$releases/download/v1.5.0/GitStore-v1.5.0.apk", release?.downloadUrl)
    }

    @Test
    fun releaseFromRedirect_ignoresAnythingWithoutATag() {
        assertNull(GitStoreSelfUpdate.releaseFromRedirect(null))
        assertNull(GitStoreSelfUpdate.releaseFromRedirect(releases))
    }

    @Test
    fun compareVersions_ordersSemverTags() {
        assertTrue(GitStoreSelfUpdate.compareVersions("v1.5.0", "1.4.1") > 0)
        assertTrue(GitStoreSelfUpdate.compareVersions("1.4.1", "v1.5.0") < 0)
        assertEquals(0, GitStoreSelfUpdate.compareVersions("v1.5.0", "1.5.0"))
        assertTrue(GitStoreSelfUpdate.compareVersions("1.5.1", "1.5.0") > 0)
    }
}

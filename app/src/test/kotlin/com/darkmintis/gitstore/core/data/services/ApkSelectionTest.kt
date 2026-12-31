package com.darkmintis.gitstore.core.data.services

import com.darkmintis.gitstore.core.domain.model.GithubAsset
import com.darkmintis.gitstore.core.domain.model.GithubUser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApkSelectionTest {
    private val arm64 = listOf("arm64-v8a", "armeabi-v7a", "armeabi")
    private val arm64Only = listOf("arm64-v8a")
    private val arm32 = listOf("armeabi-v7a", "armeabi")
    private val x86 = listOf("x86")
    private val x64 = listOf("x86_64", "x86", "arm64-v8a")

    private fun asset(name: String, size: Long = 1_000_000) = GithubAsset(
        id = name.hashCode().toLong(),
        name = name,
        contentType = "application/vnd.android.package-archive",
        size = size,
        downloadUrl = "https://example.com/$name",
        uploader = GithubUser(id = 1, login = "a", avatarUrl = "", htmlUrl = ""),
    )

    private fun pick(deviceAbis: List<String>, vararg assets: GithubAsset) =
        selectPrimaryApk(assets.toList(), deviceAbis)?.name

    @Test
    fun `app names that merely contain arm are universal`() {
        listOf("SimpleAlarm.apk", "charm-1.2.apk", "Swarm_v3.apk", "PharmacyApp.apk", "armada.apk")
            .forEach { name ->
                listOf(arm64, arm32, x86, x64).forEach { device ->
                    assertTrue(isApkCompatible(name, device), "$name on $device")
                }
            }
    }

    @Test
    fun `64-bit ARM builds are recognised in their usual spellings`() {
        listOf(
            "app-arm64-v8a-release.apk", "app-arm64.apk", "app_aarch64.apk",
            "app-arm-v8a.apk", "app-armv8a.apk", "app-ARM64.apk",
        ).forEach { name ->
            assertTrue(isApkCompatible(name, arm64), "$name on arm64")
            assertFalse(isApkCompatible(name, arm32), "$name on 32-bit ARM")
            assertFalse(isApkCompatible(name, x86), "$name on x86")
        }
    }

    @Test
    fun `32-bit ARM builds run on 32-bit ARM and on arm64 that still supports them`() {
        listOf(
            "app-armeabi-v7a.apk", "app-armv7.apk", "app-arm-v7a.apk",
            "app-arm.apk", "app-arm32.apk", "app_armhf.apk",
        ).forEach { name ->
            assertTrue(isApkCompatible(name, arm32), "$name on 32-bit ARM")
            assertTrue(isApkCompatible(name, arm64), "$name on arm64")
            assertFalse(isApkCompatible(name, arm64Only), "$name on 64-bit-only arm64")
            assertFalse(isApkCompatible(name, x86), "$name on x86")
        }
    }

    @Test
    fun `32-bit x86 does not accept 64-bit x86`() {
        listOf("app-x86_64.apk", "app-x86-64.apk", "app-amd64.apk", "app-x64.apk").forEach { name ->
            assertTrue(isApkCompatible(name, x64), "$name on x86_64")
            assertFalse(isApkCompatible(name, x86), "$name on x86")
            assertFalse(isApkCompatible(name, arm64), "$name on arm64")
        }
        assertTrue(isApkCompatible("app-x86.apk", x86))
        assertTrue(isApkCompatible("app-i686.apk", x86))
    }

    @Test
    fun `a fat APK naming several ABIs matches any of them`() {
        val name = "app-arm64-v8a+armeabi-v7a.apk"
        assertTrue(isApkCompatible(name, arm64Only))
        assertTrue(isApkCompatible(name, arm32))
        assertFalse(isApkCompatible(name, x86))
    }

    @Test
    fun `native build beats a larger universal one`() {
        assertEquals(
            "app-arm64-v8a.apk",
            pick(
                arm64,
                asset("app-universal.apk", size = 60_000_000),
                asset("app-arm64-v8a.apk", size = 20_000_000),
            ),
        )
    }

    @Test
    fun `universal beats a secondary ABI`() {
        assertEquals(
            "app-universal.apk",
            pick(
                arm64,
                asset("app-armeabi-v7a.apk", size = 90_000_000),
                asset("app-universal.apk", size = 60_000_000),
            ),
        )
    }

    @Test
    fun `a 32-bit ARM phone never picks the arm64 build`() {
        assertEquals(
            "app-armeabi-v7a.apk",
            pick(
                arm32,
                asset("app-arm64-v8a.apk", size = 30_000_000),
                asset("app-armeabi-v7a.apk", size = 20_000_000),
            ),
        )
    }

    @Test
    fun `size still decides between builds of the same kind`() {
        assertEquals(
            "app-full.apk",
            pick(arm64, asset("app-lite.apk", size = 1_000), asset("app-full.apk", size = 2_000)),
        )
    }

    @Test
    fun `no assets means no pick`() {
        assertNull(selectPrimaryApk(emptyList(), arm64))
    }
}

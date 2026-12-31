package com.darkmintis.gitstore.core.data.services

import com.darkmintis.gitstore.core.domain.model.GithubAsset

/**
 * How each Android ABI is spelled in APK file names. Bare "arm" and "x64" must stand alone,
 * otherwise an app called "SimpleAlarm" looks like an ARM build.
 */
private val ABI_NAME_PATTERNS = mapOf(
    "arm64-v8a" to Regex("arm[-_]?64|aarch64|arm[-_]?v8"),
    "armeabi-v7a" to Regex(
        "armeabi|arm[-_]?v7|arm[-_]?32|(?<![a-z])arm(?:hf)?(?![a-z0-9]|[-_](?:v8|64))"
    ),
    "x86_64" to Regex("x86[-_]?64|amd64|(?<![a-z])x64"),
    "x86" to Regex("x86(?![-_]?64)|i[36]86"),
)

/** ABIs named in [fileName]. Empty means a universal APK. */
private fun apkAbis(fileName: String): Set<String> {
    val name = fileName.lowercase()
    return ABI_NAME_PATTERNS.filterValues { it.containsMatchIn(name) }.keys
}

/** [deviceAbis] is Build.SUPPORTED_ABIS, most preferred first. */
internal fun isApkCompatible(fileName: String, deviceAbis: List<String>): Boolean {
    val abis = apkAbis(fileName)
    return abis.isEmpty() || abis.any { it in deviceAbis }
}

/** Lower is better: the device's own ABI, then universal, then ABIs it can also run. */
private fun abiPreference(fileName: String, deviceAbis: List<String>): Int {
    val abis = apkAbis(fileName)
    if (abis.isEmpty()) return 1
    val best = deviceAbis.indexOfFirst { it in abis }
    return when (best) {
        -1 -> Int.MAX_VALUE
        0 -> 0
        else -> best + 1
    }
}

/** Best ABI match first; the larger file breaks ties. */
internal fun selectPrimaryApk(assets: List<GithubAsset>, deviceAbis: List<String>): GithubAsset? =
    assets.minWithOrNull(
        compareBy<GithubAsset> { abiPreference(it.name, deviceAbis) }
            .thenByDescending { it.size }
    )

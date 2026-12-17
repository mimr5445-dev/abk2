package com.example.update

/**
 * A published app update, parsed from the release asset `update.json`.
 *
 * The first install ships the full APK. Every release afterwards can also ship
 * a tiny delta patch that is applied ON TOP of the currently installed APK,
 * so the device only downloads the update — not the whole app again.
 */
data class ReleaseUpdate(
    val versionCode: Long,
    val versionName: String,
    val tag: String,
    val apkUrl: String,
    val apkSha256: String,
    val apkSize: Long,
    val patchUrl: String? = null,
    val patchSha256: String? = null,
    val patchSize: Long? = null,
    val patchBaseSha256: String? = null,
    val patchFromVersionCode: Long? = null
) {
    /** True when a delta patch exists at all. */
    val hasPatch: Boolean
        get() = patchUrl != null && patchSha256 != null && patchBaseSha256 != null
}

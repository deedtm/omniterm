package io.github.deedtm.omniterm.domain.model

/**
 * Result of checking GitHub Releases for a newer OmniTerm build matching the device ABI.
 */
data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val releaseName: String,
    val releaseNotes: String,
    val releasePageUrl: String,
    val apkDownloadUrl: String?,
    val matchedAbi: String?,
    val isUpdateAvailable: Boolean,
)

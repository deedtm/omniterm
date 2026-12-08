package io.github.deedtm.omniterm.data.update

import android.content.Context
import android.os.Build
import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.core.text.SemVerComparator
import io.github.deedtm.omniterm.data.local.db.dataJson
import io.github.deedtm.omniterm.domain.model.AppUpdateInfo
import io.github.deedtm.omniterm.domain.repository.AppUpdateRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Checks public GitHub Releases (deedtm/omniterm) for newer versions and automatically
 * selects the APK asset matching the device's primary CPU architecture (ABI).
 */
class GitHubUpdateChecker(
    private val context: Context,
    private val httpClient: HttpClient,
    private val dispatchers: DispatcherProvider,
    private val owner: String = DEFAULT_REPO_OWNER,
    private val repo: String = DEFAULT_REPO_NAME,
) : AppUpdateRepository {

    override val currentVersionName: String
        get() = runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName?.takeIf { it.isNotBlank() } ?: "0.0.0"
        }.getOrDefault("0.0.0")

    override suspend fun checkForUpdate(): AppResult<AppUpdateInfo> = withContext(dispatchers.io) {
        val current = currentVersionName
        val url = "https://api.github.com/repos/$owner/$repo/releases/latest"
        try {
            val response = httpClient.get(url) {
                header("Accept", "application/vnd.github+json")
                header("User-Agent", "OmniTerm/$current")
            }
            if (response.status == HttpStatusCode.NotFound) {
                return@withContext AppResult.Success(
                    AppUpdateInfo(
                        currentVersion = current,
                        latestVersion = current,
                        releaseName = "v$current",
                        releaseNotes = "",
                        releasePageUrl = "https://github.com/$owner/$repo/releases",
                        apkDownloadUrl = null,
                        matchedAbi = null,
                        isUpdateAvailable = false,
                    ),
                )
            }
            if (!response.status.isSuccess()) {
                return@withContext AppResult.Failure(
                    AppError.Network("GitHub вернул HTTP ${response.status.value}"),
                )
            }
            val body = response.bodyAsText()
            parseLatestRelease(
                rawJson = body,
                currentVersion = current,
                supportedAbis = Build.SUPPORTED_ABIS.toList(),
                fallbackReleasesUrl = "https://github.com/$owner/$repo/releases",
            )
        } catch (ex: Exception) {
            AppResult.Failure(AppError.Network(ex.message ?: "Не удалось проверить обновления"))
        }
    }

    @Serializable
    private data class GitHubReleaseDto(
        @SerialName("tag_name") val tagName: String = "",
        val name: String = "",
        val body: String = "",
        @SerialName("html_url") val htmlUrl: String = "",
        val assets: List<GitHubAssetDto> = emptyList(),
    )

    @Serializable
    private data class GitHubAssetDto(
        val name: String = "",
        @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    )

    companion object {
        const val DEFAULT_REPO_OWNER = "deedtm"
        const val DEFAULT_REPO_NAME = "omniterm"

        internal fun parseLatestRelease(
            rawJson: String,
            currentVersion: String,
            supportedAbis: List<String>,
            fallbackReleasesUrl: String,
        ): AppResult<AppUpdateInfo> {
            val dto = runCatching { dataJson.decodeFromString<GitHubReleaseDto>(rawJson) }
                .getOrElse { ex ->
                    return AppResult.Failure(AppError.Parse("Ошибка разбора ответа GitHub: ${ex.message}"))
                }
            val latest = SemVerComparator.normalize(dto.tagName.ifBlank { dto.name })
            if (latest.isBlank()) {
                return AppResult.Failure(AppError.Parse("Не удалось определить версию релиза"))
            }

            val apkAssets = dto.assets.filter {
                it.name.endsWith(".apk", ignoreCase = true) &&
                    it.browserDownloadUrl.startsWith("http", ignoreCase = true)
            }

            var matchedAbi: String? = null
            var chosenAsset: GitHubAssetDto? = null
            for (abi in supportedAbis) {
                val found = apkAssets.firstOrNull { it.name.contains(abi, ignoreCase = true) }
                if (found != null) {
                    matchedAbi = abi
                    chosenAsset = found
                    break
                }
            }
            if (chosenAsset == null) {
                chosenAsset = apkAssets.firstOrNull { it.name.contains("universal", ignoreCase = true) }
                    ?: apkAssets.firstOrNull()
            }

            val isNewer = SemVerComparator.isNewer(candidate = latest, current = currentVersion)
            return AppResult.Success(
                AppUpdateInfo(
                    currentVersion = SemVerComparator.normalize(currentVersion),
                    latestVersion = latest,
                    releaseName = dto.name.ifBlank { "v$latest" },
                    releaseNotes = dto.body.trim().take(1200),
                    releasePageUrl = dto.htmlUrl.ifBlank { fallbackReleasesUrl },
                    apkDownloadUrl = chosenAsset?.browserDownloadUrl,
                    matchedAbi = matchedAbi,
                    isUpdateAvailable = isNewer,
                ),
            )
        }
    }
}

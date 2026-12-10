package io.github.deedtm.omniterm.data.platform

import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.data.ai.LlmAudioInput
import io.github.deedtm.omniterm.data.ai.LlmRawResponse
import io.github.deedtm.omniterm.data.ai.LocalLlmProvider
import io.github.deedtm.omniterm.data.parser.document.PdfTextStructureExtractor
import io.github.deedtm.omniterm.domain.model.AiCoreDownloadProgress
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Abstracts Android vs iOS OS services needed by shared :data repositories.
 */
interface PlatformEnvironment {
    val currentAppVersion: String
    val platformPackageExtension: String
    val supportedAbis: List<String>
    val systemLanguageCode: String
    val deviceModel: String
    val systemVersion: String

    fun tdLibDatabaseDir(): String
    fun tdLibFilesDir(): String
    fun clearTdLibDirectories()

    fun persistReadPermission(uriString: String)
    fun persistLocalSourceCopy(uriString: String, displayName: String): String = uriString
    fun deleteLocalSourceCopyIfOwned(uriString: String) {}
    fun readBytesFromUri(uriString: String): ByteArray?
    fun readTextFromUri(uriString: String): String?
    fun encodeImageAttachmentToBase64Jpeg(uriString: String): String?
}

data class ParsedPdf(
    val contentHash: String,
    val extracted: PdfTextStructureExtractor.ExtractedDocumentResult,
)

interface PdfDocumentReader {
    fun parse(
        sourceId: String,
        sourceTitle: String,
        uriString: String,
    ): ParsedPdf
}

class UnavailableLocalLlmProvider(
    private val reason: String = "Локальный AI (AICore) доступен только на поддерживаемых Android-устройствах",
) : LocalLlmProvider {
    override suspend fun checkAvailability(): LlmAvailability = LlmAvailability.Unavailable(reason)

    override suspend fun listModels(): AppResult<List<String>> = AppResult.Success(emptyList())

    override fun downloadModel(): Flow<AiCoreDownloadProgress> =
        flowOf(AiCoreDownloadProgress.Failed(reason))

    override suspend fun runPingTest(): AppResult<String> =
        AppResult.Failure(AppError.AiCoreUnavailable(reason))

    override suspend fun completeJson(
        systemPrompt: String,
        userPrompt: String,
        modelId: String,
        maxOutputTokens: Int,
        imagesBase64Jpeg: List<String>,
        audioInputs: List<LlmAudioInput>,
    ): AppResult<LlmRawResponse> = AppResult.Failure(AppError.AiCoreUnavailable(reason))
}

internal expect class PlatformLock() {
    fun <T> withLock(block: () -> T): T
}

internal expect fun secureRandomBytes(count: Int): ByteArray

internal expect fun unzipMatchingEntries(
    zipBytes: ByteArray,
    maxTotalBytes: Long,
    filter: (String) -> Boolean,
): Map<String, ByteArray>

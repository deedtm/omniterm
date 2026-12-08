package io.github.deedtm.omniterm.domain.model

sealed interface LlmAvailability {
    data object Available : LlmAvailability
    data object NeedsDownload : LlmAvailability
    data object Downloading : LlmAvailability
    data object MissingApiKey : LlmAvailability
    data class Unavailable(val reason: String) : LlmAvailability
}

sealed interface AiCoreDownloadProgress {
    data object Started : AiCoreDownloadProgress
    data class Progress(val bytesDownloaded: Long) : AiCoreDownloadProgress
    data object Completed : AiCoreDownloadProgress
    data class Failed(val message: String) : AiCoreDownloadProgress
}

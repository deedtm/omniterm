package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

/**
 * User identity and global academic preferences stored strictly on-device.
 */
@Serializable
data class StudentProfile(
    val fullName: String = "",
    val groupCode: String = "",
    val globalStudyNotes: String = "",
    val termEndEpochDay: Long? = null,
    val anonymizeCloudPrompts: Boolean = true,
    val onboardingCompleted: Boolean = false,
)

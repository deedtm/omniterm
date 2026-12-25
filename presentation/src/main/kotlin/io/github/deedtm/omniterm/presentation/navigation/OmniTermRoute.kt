package io.github.deedtm.omniterm.presentation.navigation

sealed class OmniTermRoute(val route: String) {
    data object Onboarding : OmniTermRoute("onboarding")
    data object Dashboard : OmniTermRoute("dashboard")
    data object Week : OmniTermRoute("week")
    data object Subjects : OmniTermRoute("subjects")
    data object SubjectDetail : OmniTermRoute("subject/{subjectId}") {
        fun create(subjectId: String): String = "subject/$subjectId"
    }
    data object Settings : OmniTermRoute("settings")
}

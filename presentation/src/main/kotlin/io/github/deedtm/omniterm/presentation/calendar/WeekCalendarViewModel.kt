package io.github.deedtm.omniterm.presentation.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.model.WeekOverloadSummary
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.usecase.ExportCalendarIcsUseCase
import io.github.deedtm.omniterm.domain.usecase.ObserveCalendarScheduleUseCase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WeekCalendarUiState(
    val todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    val weeks: List<WeekOverloadSummary> = emptyList(),
    val termEndEpochDay: Long? = null,
)

class WeekCalendarViewModel(
    observeCalendarSchedule: ObserveCalendarScheduleUseCase,
    private val exportCalendarIcs: ExportCalendarIcsUseCase,
    private val profileRepository: ProfileRepository,
) : ViewModel() {

    val uiState: StateFlow<WeekCalendarUiState> = combine(
        observeCalendarSchedule(),
        profileRepository.observeProfile(),
    ) { weeks, profile ->
        WeekCalendarUiState(
            todayEpochDay = DateTimeUtils.currentEpochDay(),
            weeks = weeks,
            termEndEpochDay = profile.termEndEpochDay,
        )
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = WeekCalendarUiState(),
        )

    fun setTermEndEpochDay(epochDay: Long?) {
        viewModelScope.launch {
            val profile = profileRepository.observeProfile().first()
            profileRepository.saveProfile(profile.copy(termEndEpochDay = epochDay))
        }
    }

    suspend fun buildIcsExport(): AppResult<String> = exportCalendarIcs()
}

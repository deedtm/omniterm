package io.github.deedtm.omniterm.presentation.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.model.WeekOverloadSummary
import io.github.deedtm.omniterm.domain.usecase.ExportCalendarIcsUseCase
import io.github.deedtm.omniterm.domain.usecase.ObserveCalendarScheduleUseCase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class WeekCalendarUiState(
    val todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    val weeks: List<WeekOverloadSummary> = emptyList(),
)

class WeekCalendarViewModel(
    observeCalendarSchedule: ObserveCalendarScheduleUseCase,
    private val exportCalendarIcs: ExportCalendarIcsUseCase,
) : ViewModel() {

    val uiState: StateFlow<WeekCalendarUiState> = observeCalendarSchedule()
        .map { weeks ->
            WeekCalendarUiState(
                todayEpochDay = DateTimeUtils.currentEpochDay(),
                weeks = weeks,
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = WeekCalendarUiState(),
        )

    suspend fun buildIcsExport(): AppResult<String> = exportCalendarIcs()
}

package io.github.deedtm.omniterm.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import io.github.deedtm.omniterm.domain.model.WidgetSnapshot
import io.github.deedtm.omniterm.domain.usecase.BuildWidgetSnapshotUseCase
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

object WidgetSnapshotStore : KoinComponent {
    private const val PREFS_NAME = "omniterm_widget_snapshot"
    private const val KEY_JSON = "snapshot_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val buildWidgetSnapshot: BuildWidgetSnapshotUseCase by inject()

    fun save(context: Context, snapshot: WidgetSnapshot) {
        val raw = runCatching { json.encodeToString(snapshot) }.getOrNull() ?: return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, raw)
            .apply()
    }

    fun load(context: Context): WidgetSnapshot {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_JSON, null)
            ?: return WidgetSnapshot()
        return runCatching { json.decodeFromString<WidgetSnapshot>(raw) }
            .getOrDefault(WidgetSnapshot())
    }

    suspend fun refreshAndReturn(context: Context): WidgetSnapshot? = runCatching {
        val snap = buildWidgetSnapshot()
        save(context, snap)
        snap
    }.getOrNull()

    suspend fun refreshFromDomain(context: Context) {
        runCatching {
            val snap = buildWidgetSnapshot()
            save(context, snap)
            OmniTermGlanceWidget().updateAll(context)
        }
    }
}

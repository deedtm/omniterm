package io.github.deedtm.omniterm.data.worker

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger

/**
 * Tracks whether any OmniTerm Activity is currently visible (foreground) so background AI jobs
 * only post a completion notification when the user left the app, and automatically dismiss that
 * notification as soon as the user returns to the app.
 */
class AppForegroundTracker(
    private val onEnteredForeground: () -> Unit = {},
) : Application.ActivityLifecycleCallbacks {

    private val startedCount = AtomicInteger(0)
    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    override fun onActivityStarted(activity: Activity) {
        val prev = startedCount.getAndIncrement()
        if (prev <= 0) {
            _isForeground.value = true
            onEnteredForeground()
        }
    }

    override fun onActivityResumed(activity: Activity) {
        if (!_isForeground.value) {
            _isForeground.value = true
        }
        onEnteredForeground()
    }

    override fun onActivityStopped(activity: Activity) {
        val remaining = startedCount.decrementAndGet().coerceAtLeast(0)
        if (remaining == 0) {
            startedCount.set(0)
            _isForeground.value = false
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

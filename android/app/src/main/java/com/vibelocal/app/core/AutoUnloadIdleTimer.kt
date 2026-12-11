package com.vibelocal.app.core

import android.os.SystemClock
import com.vibelocal.app.data.AppPrefs
import com.vibelocal.app.data.VibeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Guard #4 — idle auto-unload.
 *
 * Coroutine countdown, default 300 s, configurable 60–1800 s from the UI.
 * Every chat/load interaction calls [touch].
 *
 * The countdown only runs while the app is in the background: a model
 * that unloads five minutes into a conversation is a bug, not a
 * feature — the user loads once and chats whenever. While the app is
 * in the foreground the native engine's idle timer is synced to
 * [FOREGROUND_IDLE_SECS] (86 400 s, the most the engine accepts), so
 * neither timer can fire. When the app is backgrounded the user's
 * configured timeout applies (and the native timer is synced to it as
 * a backstop), so RAM is still returned after the app is left alone.
 * [arm] after a successful load, [disarm] after an explicit unload.
 *
 * Cost, stated plainly: a loaded model stays resident in RAM while
 * the app is open. On a 12 GB phone with a ~1 GB model that is fine;
 * the user unloads from the sheet, and the system can still reclaim
 * memory under pressure.
 */
class AutoUnloadIdleTimer(
    private val repository: VibeRepository,
    private val scope: CoroutineScope,
    private val prefs: AppPrefs,
) {

    private val _timeoutSecs = MutableStateFlow(prefs.idleTimeoutSecs)
    val timeoutSecs: StateFlow<Int> = _timeoutSecs.asStateFlow()

    private val _armed = MutableStateFlow(false)
    val armed: StateFlow<Boolean> = _armed.asStateFlow()

    private var job: Job? = null

    @Volatile
    private var lastActivity: Long = SystemClock.elapsedRealtime()

    /** True once the app is backgrounded; the countdown only runs then. */
    @Volatile
    private var inBackground = false

    /** Syncs the native engine's idle timer to the effective timeout:
     * the user's configured value in the background, effectively never
     * while the app is in the foreground. */
    private fun syncNative() {
        val effective = if (inBackground) _timeoutSecs.value else FOREGROUND_IDLE_SECS
        scope.launch { repository.setIdleTimeout(effective) }
    }

    /** The app went to the background: start the idle countdown with the
     * user's configured timeout, so RAM is returned after the app is
     * left alone. */
    fun onAppBackgrounded() {
        inBackground = true
        syncNative()
        if (_armed.value) restart()
    }

    /** The app came to the foreground: stop counting; the model stays
     * loaded while the app is open. */
    fun onAppForegrounded() {
        inBackground = false
        job?.cancel()
        job = null
        syncNative()
    }

    fun setTimeout(seconds: Int) {
        val clamped = seconds.coerceIn(AppPrefs.MIN_IDLE_TIMEOUT, AppPrefs.MAX_IDLE_TIMEOUT)
        prefs.idleTimeoutSecs = clamped
        _timeoutSecs.value = clamped
        syncNative()
        if (_armed.value) touch()
    }

    /** Start counting down (call after a model load succeeded). In the
     * foreground this only syncs the native timer — the countdown
     * itself starts when the app is backgrounded. */
    fun arm() {
        _armed.value = true
        lastActivity = SystemClock.elapsedRealtime()
        syncNative()
        if (inBackground) restart()
    }

    /** Stop counting (call after an explicit unload). */
    fun disarm() {
        _armed.value = false
        job?.cancel()
        job = null
    }

    /** Reset the countdown; call on every chat/load interaction. Only
     * restarts the countdown in the background — in the foreground
     * there is nothing counting down. */
    fun touch() {
        lastActivity = SystemClock.elapsedRealtime()
        if (_armed.value && inBackground) restart()
    }

    private fun restart() {
        job?.cancel()
        job = scope.launch {
            while (_armed.value && isActive) {
                val timeoutMs = _timeoutSecs.value * 1000L
                val elapsed = SystemClock.elapsedRealtime() - lastActivity
                val remaining = timeoutMs - elapsed
                if (remaining <= 0L) {
                    repository.setIdleTimeout(_timeoutSecs.value)
                    repository.unloadModel()
                    _armed.value = false
                    break
                }
                delay(minOf(remaining, TICK_MS))
            }
        }
    }

    companion object {
        private const val TICK_MS = 1_000L

        /** Native idle timeout while the app is in the foreground: 24 h,
         * the most the engine accepts — effectively never. */
        private const val FOREGROUND_IDLE_SECS = 86_400
    }
}
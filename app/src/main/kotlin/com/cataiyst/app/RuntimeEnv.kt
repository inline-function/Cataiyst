package com.cataiyst.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.sync.Mutex

/**
 * The one place that knows whether the bundled Termux prefix is usable.
 *
 * The archive travels inside the APK, so "install the app" now includes the runtime; the first
 * screen that needs a shell or git triggers the unpack and watches [state]. A single mutex means
 * two pages opening at once still extract once, and the state is Compose state so both pages show
 * the same progress instead of each inventing its own spinner.
 */
internal object RuntimeEnv {

    sealed interface State {
        data object Idle : State
        data class Working(val count: Int) : State
        data object Ready : State
        data class Failed(val message: String) : State
    }

    var state by mutableStateOf<State>(State.Idle)
        private set

    /**
     * Fast path: an installed prefix is a couple of `File` checks, safe to call on every
     * composition. The slow path is a single-flight unpack.
     */
    fun ready(context: Context): Boolean = LinuxRootfs.isReady(context)

    suspend fun ensure(context: Context): Boolean {
        if (LinuxRootfs.isReady(context)) {
            state = State.Ready
            return true
        }
        gate.lock()
        try {
            if (LinuxRootfs.isReady(context)) {
                state = State.Ready
                return true
            }
            state = State.Working(0)
            val outcome = LinuxRootfs.unpack(context) { count ->
                state = State.Working(count)
            }
            state = if (outcome is Outcome.Done) State.Ready else State.Failed(outcome.message)
            return outcome is Outcome.Done
        } finally {
            gate.unlock()
        }
    }

    /** The settings row after a manual reinstall: force the next [ensure] to extract again. */
    suspend fun reinstall(context: Context): Boolean {
        LinuxRootfs.root(context).deleteRecursively()
        RuntimeEnv.state = State.Idle
        return ensure(context)
    }

    private val gate = Mutex()
}

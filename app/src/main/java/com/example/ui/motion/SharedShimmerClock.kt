package com.example.ui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Single shared low-overhead shimmer clock (~30fps) powering all VerificationBadge
 * and Liked Heart diagonal glass sheen sweeps.
 *
 * Eliminates dozens of per-item rememberInfiniteTransition allocations across Feed,
 * Reels, Comments, Stories, and Lists — keeping 100% of visual shine while cutting
 * GPU/CPU load and device heat significantly.
 *
 * Automatically stops ticking the instant zero composables are subscribed.
 */
object SharedShimmerClock {
    private const val TICK_MS = 33L // ~30 fps — smooth visual sweep, half the GPU cost
    private const val CYCLE_MS = 2400L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val activeListeners = AtomicInteger(0)
    private var tickJob: Job? = null

    private val _phase = MutableStateFlow(-1.2f)
    val phase: StateFlow<Float> = _phase.asStateFlow()

    fun retain() {
        val count = activeListeners.incrementAndGet()
        if (count == 1 && tickJob?.isActive != true) {
            tickJob = scope.launch {
                val startedAt = System.currentTimeMillis()
                while (isActive && activeListeners.get() > 0) {
                    val elapsed = (System.currentTimeMillis() - startedAt) % CYCLE_MS
                    val frac = elapsed.toFloat() / CYCLE_MS.toFloat()
                    _phase.value = -1.2f + (3.4f * frac) // sweeps -1.2 -> 2.2
                    delay(TICK_MS)
                }
            }
        }
    }

    fun release() {
        val remaining = activeListeners.decrementAndGet().coerceAtLeast(0)
        if (remaining == 0) {
            activeListeners.set(0)
            tickJob?.cancel()
            tickJob = null
        }
    }
}

@Composable
fun rememberSharedShimmerOffset(active: Boolean = true): State<Float> {
    DisposableEffect(active) {
        if (active) {
            SharedShimmerClock.retain()
        }
        onDispose {
            if (active) {
                SharedShimmerClock.release()
            }
        }
    }
    return if (active) {
        SharedShimmerClock.phase.collectAsState()
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(-2f) }
    }
}

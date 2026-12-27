package com.example.ui

import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner

/**
 * ZEGO creates the Express dispatcher inside the prebuilt fragment's onCreate.
 * Fragment ON_CREATE runs just after that method, before its preview view starts.
 * All operations, including explicit close on session failure, run on the main thread.
 */
internal class LiveEngineBinding(
    private val lifecycle: Lifecycle,
    private val add: () -> Unit,
    private val remove: () -> Unit,
    private val onUnavailable: () -> Unit
) : DefaultLifecycleObserver {
    private var registered = false
    private var closed = false

    fun bind() {
        if (!closed) lifecycle.addObserver(this)
    }

    override fun onCreate(owner: LifecycleOwner) {
        if (closed || registered) return
        try {
            add()
        } catch (e: RuntimeException) {
            // Never remove a listener that the SDK failed to register.
            Log.w("LiveEngineBinding", "Listener setup failed (${e.javaClass.simpleName})")
            close()
            onUnavailable()
            return
        }
        registered = true
        if (closed) detach() // SDK called back synchronously during registration.
    }

    override fun onDestroy(owner: LifecycleOwner) = close()

    fun close() {
        if (closed) return
        closed = true
        lifecycle.removeObserver(this)
        if (registered) detach()
    }

    private fun detach() {
        registered = false
        try {
            remove()
        } catch (e: RuntimeException) {
            // The SDK can already have discarded its dispatcher on a room error.
            Log.w("LiveEngineBinding", "Listener already unavailable (${e.javaClass.simpleName})")
        }
    }
}

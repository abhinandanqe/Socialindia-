package com.example.ui

import android.content.Context
import android.content.SharedPreferences

internal class ChatDraft(
    context: Context,
    owner: String,
    peer: String
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("direct_drafts", Context.MODE_PRIVATE)
    private val key: String = "$owner:$peer"

    fun read(): String = prefs.getString(key, "").orEmpty()

    fun write(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putString(key, text.take(2000)).apply()
        }
    }
}

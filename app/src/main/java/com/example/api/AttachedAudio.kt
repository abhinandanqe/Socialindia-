package com.example.api

/** Never invent a replacement song from the title of an uploaded post. */
internal fun attachedPostAudioUrl(raw: String?, title: String?): String? {
    val url = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (title?.trim()?.lowercase() in setOf("original audio", "original sound", "no music")) return null
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return null
    return url.takeIf { uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null }
}

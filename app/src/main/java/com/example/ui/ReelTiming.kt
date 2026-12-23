package com.example.ui

private val chapterPattern = Regex("([0-9]{1,3}):([0-5][0-9])")

internal fun chapterMillis(word: String): Long? {
    val match = chapterPattern.matchEntire(word) ?: return null
    val minutes = match.groupValues[1].toLong()
    val seconds = match.groupValues[2].toLong()
    return (minutes * 60L + seconds) * 1000L
}

internal fun musicPosition(position: Long, duration: Long): Long =
    if (duration > 0L) position % duration else position

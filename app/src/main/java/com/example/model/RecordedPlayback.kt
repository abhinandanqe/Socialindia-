package com.example.model

internal data class RecordedPlayback(
    val milliseconds: Long,
    val averageSeconds: Double?,
    val completionPercent: Int?
) {
    companion object {
        fun from(data: Map<String, Any>, views: Int): RecordedPlayback {
            val rawWatch = data["watchTimeMs"] ?: data["trialWatchTimeMs"]
            val ms = (rawWatch as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
            val completions = (data["completedViews"] as? Number)?.toLong()
            val average = if (views > 0 && ms > 0L) {
                (ms / 1000.0) / views.toDouble()
            } else {
                null
            }
            val percent = if (views > 0 && completions != null && completions in 0L..views.toLong()) {
                ((completions * 100L) / views.toLong()).toInt()
            } else {
                null
            }
            return RecordedPlayback(
                milliseconds = ms,
                averageSeconds = average,
                completionPercent = percent
            )
        }
    }
}

package com.example.utils

import com.example.api.ITunesTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioColorUtilsTest {

    @Test
    fun formatDuration_formatsMinutesAndSecondsZeroPadded() {
        assertEquals("0:00", AudioColorUtils.formatDuration(-5))
        assertEquals("0:09", AudioColorUtils.formatDuration(9))
        assertEquals("1:45", AudioColorUtils.formatDuration(105))
        assertEquals("3:01", AudioColorUtils.formatDuration(181))
    }

    @Test
    fun darkenRgbToLightness_darkensBrightColorToTargetRangeWithOpaqueAlpha() {
        val brightWhite = 0xFFFFFFFF.toInt()
        val darkened = AudioColorUtils.darkenRgbToLightness(brightWhite, targetLightness = 0.30f)
        assertEquals(0xFF, (darkened ushr 24) and 0xFF)
        val r = ((darkened ushr 16) and 0xFF) / 255f
        val g = ((darkened ushr 8) and 0xFF) / 255f
        val b = (darkened and 0xFF) / 255f
        val lightness = (maxOf(r, g, b) + minOf(r, g, b)) / 2f
        assertTrue("Expected darkened lightness ~0.30, got $lightness", lightness in 0.25f..0.35f)
    }

    @Test
    fun trackStableKey_prefersPreviewUrlThenIdThenNameArtist() {
        val urlTrack = ITunesTrack(id = 42L, name = "A", artistName = "B", previewUrl = "https://audio.example/1.m4a")
        assertEquals("https://audio.example/1.m4a", AudioColorUtils.trackStableKey(urlTrack))

        val idTrack = ITunesTrack(id = 42L, name = "A", artistName = "B", previewUrl = "")
        assertEquals("42", AudioColorUtils.trackStableKey(idTrack))

        val fallbackTrack = ITunesTrack(id = null, name = "Song", artistName = "Artist", previewUrl = null)
        assertEquals("Song_Artist", AudioColorUtils.trackStableKey(fallbackTrack))
    }

    @Test
    fun filterSavedTracks_matchesTitleOrArtistCaseInsensitively() {
        val list = listOf(
            ITunesTrack(id = 1L, name = "Midnight Rain", artistName = "Riya"),
            ITunesTrack(id = 2L, name = "Morning Sun", artistName = "Kabir")
        )
        assertEquals(2, AudioColorUtils.filterSavedTracks(list, "").size)
        assertEquals(listOf(list[0]), AudioColorUtils.filterSavedTracks(list, "midnight"))
        assertEquals(listOf(list[1]), AudioColorUtils.filterSavedTracks(list, "KABIR"))
    }
}

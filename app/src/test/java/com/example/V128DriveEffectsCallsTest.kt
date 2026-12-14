package com.example

import com.example.calls.CallHistoryRepository
import com.example.ui.effects.GlobalParticleEngine
import com.example.ui.effects.SPOILER_PALETTE
import com.example.ui.effects.SharedRainbowDustBuffer
import com.example.utils.MediaResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V128DriveEffectsCallsTest {

    @Test
    fun mediaResolverHandlesDriveIdsAndCanonicalUrls() {
        val sampleId = "1B7HsRfRsKPnNNkUObBETmVNJJACmAIrg"
        assertTrue(MediaResolver.isBareDriveFileId(sampleId))
        assertEquals(sampleId, MediaResolver.extractGoogleDriveFileId(sampleId))
        assertEquals(
            sampleId,
            MediaResolver.extractGoogleDriveFileId("https://drive.google.com/file/d/$sampleId/view")
        )
        assertEquals(
            "https://drive.usercontent.google.com/download?id=$sampleId&export=download&confirm=t",
            MediaResolver.buildDriveVideoUrl(sampleId)
        )
        assertEquals(
            "https://drive.google.com/thumbnail?id=$sampleId&sz=w640",
            MediaResolver.buildDriveImageUrl(sampleId, 640)
        )
        assertTrue(MediaResolver.isEphemeralDeadHost("https://tmpfiles.org/dl/12345/video.mp4"))
        assertTrue(MediaResolver.isEphemeralDeadHost("https://uguu.se/abcd.jpg"))
        assertFalse(MediaResolver.isEphemeralDeadHost(MediaResolver.buildDriveVideoUrl(sampleId)))
    }

    @Test
    fun particleEngineAndRainbowLoaderConstantsMatchSpec() {
        assertEquals(5000, GlobalParticleEngine.MAX_PARTICLES)
        assertEquals(4000, GlobalParticleEngine.MAX_DUST_SAMPLES_PER_ITEM)
        assertEquals(3000, SharedRainbowDustBuffer.BUFFER_CAPACITY)
        assertEquals(7, SharedRainbowDustBuffer.RAINBOW_COLORS.size)
        assertEquals("telegram", SPOILER_PALETTE)
    }

    @Test
    fun callHistoryDeterministicIdIsSymmetricForCallerAndReceiver() {
        val ts = 1797226800000L
        val idA = CallHistoryRepository.generateDeterministicCallId("userA", "userB", ts)
        val idB = CallHistoryRepository.generateDeterministicCallId("userB", "userA", ts)
        assertEquals(idA, idB)
        assertNotNull(idA)
        assertTrue(idA.startsWith("call_"))
    }
}

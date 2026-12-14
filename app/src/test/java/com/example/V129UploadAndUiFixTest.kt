package com.example

import com.example.model.Video
import com.example.repository.MediaRepository
import com.example.utils.MediaResolver
import com.example.utils.VideoTranscoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V129UploadAndUiFixTest {

    @Test
    fun freeimageAndQuAxParsersProduceValidDirectCdnUrls() {
        val freeimageJson = """{"status_code":200,"image":{"url":"https://iili.io/ouF9cw7.png"}}"""
        val imgUrl = MediaRepository.parseFreeimageResponseUrl(freeimageJson)
        assertEquals("https://iili.io/ouF9cw7.png", imgUrl)
        assertTrue(VideoTranscoder.isValidRemoteMediaUrl(imgUrl))
        assertTrue(MediaResolver.isImage(imgUrl))
        assertFalse(MediaResolver.isEphemeralDeadHost(imgUrl))

        val quAxJson = """{"success":true,"files":[{"file_name":"cGKZC","url":"https://qu.ax/cGKZC"}]}"""
        val vidUrl = MediaRepository.parseQuAxResponseUrl(quAxJson, ".mp4")
        assertEquals("https://qu.ax/x/cGKZC.mp4", vidUrl)
        assertTrue(VideoTranscoder.isValidRemoteMediaUrl(vidUrl))
        assertFalse(MediaResolver.isImage(vidUrl))
        assertFalse(MediaResolver.isEphemeralDeadHost(vidUrl))

        assertEquals("", MediaRepository.parseFreeimageResponseUrl("{invalid"))
        assertNull(MediaRepository.parseQuAxResponseUrl("{}", ".mp4"))
    }

    @Test
    fun quickReelsFilterExcludesEphemeralDeadTmpfilesAndPaidPosts() {
        val candidates = listOf(
            Video(
                id = "dead_tmp",
                videoUrl = "https://tmpfiles.org/dl/1797225936/upload.mp4",
                mediaType = "video"
            ),
            Video(
                id = "dead_uguu",
                videoUrl = "https://d.uguu.se/abc123.mp4",
                mediaType = "video"
            ),
            Video(
                id = "paid_reel",
                videoUrl = "https://files.catbox.moe/paid.mp4",
                isPaidPost = true,
                mediaType = "video"
            ),
            Video(
                id = "valid_quax",
                videoUrl = "https://qu.ax/x/cGKZC.mp4",
                mediaType = "video"
            ),
            Video(
                id = "valid_drive",
                videoUrl = MediaResolver.buildDriveVideoUrl("1B7HsRfRsKPnNNkUObBETmVNJJACmAIrg"),
                mediaType = "video"
            )
        )

        val quickReels = candidates.filter {
            !it.isMediaAnImage &&
                it.videoUrl.isNotBlank() &&
                !it.isExclusiveContent &&
                !it.isPaidPost &&
                !MediaResolver.isDummyOrSampleUrl(it.videoUrl) &&
                !MediaResolver.isEphemeralDeadHost(it.videoUrl)
        }

        assertEquals(listOf("valid_quax", "valid_drive"), quickReels.map { it.id })
    }
}

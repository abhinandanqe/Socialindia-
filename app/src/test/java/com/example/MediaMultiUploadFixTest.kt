package com.example

import com.example.model.Video
import com.example.utils.MediaResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaMultiUploadFixTest {

    @Test
    fun videoModelRecognizesMultiImageCarouselEvenWithoutUrlExtensions() {
        val v = Video(
            id = "p1",
            videoUrl = "https://cdn.example.com/media/1",
            mediaType = "image",
            videoUrls = listOf(
                "https://cdn.example.com/media/1",
                "https://cdn.example.com/media/2",
                "https://cdn.example.com/media/3"
            )
        )
        assertTrue(v.isMediaAnImage)
        assertEquals(3, v.videoUrls.size)
    }

    @Test
    fun mediaResolverDistinguishesWebpJpgAndMp4() {
        assertTrue(MediaResolver.isImage("https://files.catbox.moe/abc123.webp"))
        assertTrue(MediaResolver.isImage("https://files.catbox.moe/abc123.jpg"))
        assertFalse(MediaResolver.isImage("https://files.catbox.moe/clip123.mp4"))
        assertEquals("", MediaResolver.resolveVideoUrl("https://files.catbox.moe/abc123.webp"))
    }
}

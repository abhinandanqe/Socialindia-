package com.example

import com.example.model.FirebasePost
import com.example.ui.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Date

class GalleryPlaybackTest {
    private val photo = FirebasePost(id = "photo", likesCount = 8, createdAtMillis = 3)
    private val album = FirebasePost(id = "album", postUrls = listOf("a","b"), timestamp = Date(4), viewsCount = 11)
    private val video = FirebasePost(id = "video", viewsCount = 15, likesCount = 22)
    private val posts = listOf(photo, album, video)
    private fun rows(media: GalleryMedia, order: GallerySort = GallerySort.DEFAULT) =
        galleryPosts(posts, setOf(video.id), media, order)

    @Test fun filtersUseVisibleMediaOnly() {
        assertEquals(listOf(photo), rows(GalleryMedia.PHOTOS))
        assertEquals(listOf(album), rows(GalleryMedia.ALBUMS))
        assertEquals(listOf(video), rows(GalleryMedia.VIDEOS))
        assertTrue(galleryPosts(emptyList(), setOf(video.id), GalleryMedia.VIDEOS, GallerySort.DEFAULT).isEmpty())
    }
    @Test fun sortDoesNotChangeCreatorOrder() {
        assertEquals(listOf(album, photo, video), rows(GalleryMedia.ALL, GallerySort.LATEST))
        assertEquals(listOf(video, album, photo), rows(GalleryMedia.ALL, GallerySort.VIEWS))
        assertEquals(listOf(video, photo, album), rows(GalleryMedia.ALL, GallerySort.LIKES))
        assertSame(posts, rows(GalleryMedia.ALL))
    }
    @Test fun hiddenLikesCannotChangeRanking() {
        val hidden = video.copy(hideLikes = true)
        val sorted = galleryPosts(listOf(hidden, photo), emptySet(), GalleryMedia.ALL, GallerySort.LIKES)
        assertEquals(listOf(photo, hidden), sorted)
    }
    @Test fun columnsCycleAndRecover() {
        assertEquals(2, nextGridSize(3))
        assertEquals(4, nextGridSize(2))
        assertEquals(3, nextGridSize(4))
        assertEquals(3, nextGridSize(0))
    }
    @Test fun clockSupportsLongVideos() {
        assertEquals("0:00", videoClock(-1))
        assertEquals("1:09", videoClock(69999))
        assertEquals("1:02:03", videoClock(3723000))
    }
    @Test fun tenSecondSkipClampsToMedia() {
        assertEquals(0L, skipPosition(100, 5000, false))
        assertEquals(4999L, skipPosition(100, 5000, true))
        assertEquals(21000L, skipPosition(11000, 99999, true))
        assertEquals(1000L, skipPosition(11000, 99999, false))
        assertEquals(Long.MAX_VALUE - 1, skipPosition(Long.MAX_VALUE, Long.MAX_VALUE, true))
        assertNull(skipPosition(10000, -1, true))
    }
    @Test fun seekingKeepsMusicInRange() {
        assertEquals(3000L, musicPosition(skipPosition(8000, 50000, true)!!, 15000))
        assertNull(timelinePosition(Float.NaN, 4000))
        assertEquals(3999L, timelinePosition(1f, 4000))
    }
    @Test fun vectorsHaveDistinctStates() {
        val icons = listOf(SocialGlyphs.reels, SocialGlyphs.reelsOn, SocialGlyphs.home, SocialGlyphs.homeOn,
            SocialGlyphs.search, SocialGlyphs.searchOn, SocialGlyphs.plane, SocialGlyphs.planeOn,
            SocialGlyphs.person, SocialGlyphs.personOn, SocialGlyphs.grid, SocialGlyphs.collaborators, SocialGlyphs.tagged)
        assertEquals(icons.size, icons.map { it.name }.distinct().size)
        assertTrue(icons.all { it.root.size > 0 && it.viewportWidth == 24f })
    }
}

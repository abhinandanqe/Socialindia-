package com.example

import com.example.ui.chat.DrawingStickerStore
import com.example.ui.editor.TimelineScale
import com.example.utils.CommentReactionRules
import com.example.utils.CommentReactionSnapshot
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VideoReferenceTest {
    @get:Rule val root = TemporaryFolder()

    @Test fun savedDrawingSurvivesRestartButIsPrivateToAccount() {
        val source = root.newFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val saved = DrawingStickerStore(root.root, "account/a").save(source)
        assertEquals(saved, DrawingStickerStore(root.root, "account/a").list().single())
        assertArrayEquals(source.readBytes(), saved.readBytes())
        assertTrue(DrawingStickerStore(root.root, "account/b").list().isEmpty())
    }

    @Test fun emptyExportDoesNotCreateSticker() {
        val store = DrawingStickerStore(root.root, "user")
        assertTrue(runCatching { store.save(root.newFile()) }.isFailure)
        assertTrue(store.list().isEmpty())
    }

    @Test fun seekRoundTripAcrossClipBoundaries() {
        for (zoom in listOf(0.65f, 1f, 3f)) for (density in listOf(1f, 2.625f, 4f)) {
            val scale = TimelineScale(listOf(500L, 7000L, 90000L), zoom, density)
            for (i in 0..100) {
                val fraction = i / 100f
                assertEquals(fraction, scale.fraction(scale.position(fraction)), 0.00001f)
            }
        }
    }

    @Test fun seekClampsAndRespectsUnequalWidths() {
        val scale = TimelineScale(listOf(1000L, 99000L), 1f, 1f)
        assertEquals(0f, scale.fraction(-1f), 0f)
        assertEquals(0.01f, scale.fraction(64f), 0.00001f)
        assertEquals(1f, scale.fraction(999f), 0f)
        assertEquals(0f, TimelineScale(emptyList(), 1f, 1f).fraction(1f), 0f)
    }

    @Test fun dislikeRemovesLikeAndViceVersa() {
        val like = CommentReactionRules.toggleLike(CommentReactionSnapshot())
        val down = CommentReactionRules.toggleDislike(like)
        assertEquals(CommentReactionSnapshot(disliked = true), down)
        assertEquals(like, CommentReactionRules.toggleLike(down))
        assertEquals(CommentReactionSnapshot(), CommentReactionRules.toggleDislike(down))
    }
}

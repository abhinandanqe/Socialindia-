package com.example.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChatPowerUpsTest {

    @Test
    fun `conversationKey is symmetric regardless of user order`() {
        assertEquals(
            ChatQuickReactionStore.conversationKey("alice", "bob"),
            ChatQuickReactionStore.conversationKey("bob", "alice")
        )
        assertTrue(ChatQuickReactionStore.PRESETS.contains(ChatQuickReactionStore.DEFAULT_EMOJI))
    }

    @Test
    fun `offline outbox serializes and deserializes cleanly`() {
        val sample = listOf(
            OfflineDmItem(
                id = "m1",
                conversationKey = "a_b",
                text = "Hey bhai!",
                replyToId = "r1",
                replyToText = "Kya haal?",
                createdAtMs = 1700000000000L,
                failed = true
            ),
            OfflineDmItem(
                id = "m2",
                conversationKey = "a_b",
                text = "Second message",
                createdAtMs = 1700000001000L,
                failed = false
            )
        )
        val json = OfflineDmOutboxStore.serialize(sample)
        val restored = OfflineDmOutboxStore.deserialize(json)
        assertEquals(2, restored.size)
        assertEquals("Hey bhai!", restored[0].text)
        assertEquals("r1", restored[0].replyToId)
        assertTrue(restored[0].failed)
        assertEquals("m2", restored[1].id)
    }
}

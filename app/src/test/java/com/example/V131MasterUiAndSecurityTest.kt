package com.example

import com.example.ui.ChatUpgradeCatalog
import com.example.ui.effects.GOLD_SPARKLE_COLORS
import com.example.ui.effects.GOLD_SPOILER_PALETTE
import com.example.ui.extractQrProfileHandleOrId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V131MasterUiAndSecurityTest {

    @Test
    fun spoilerPaletteSupportsShinyGoldWithBrightSparkleShades() {
        assertEquals("gold", GOLD_SPOILER_PALETTE)
        assertTrue(GOLD_SPARKLE_COLORS.size >= 4)
    }

    @Test
    fun stripSystemTagsRemovesSpoilerVanishAndVoiceTagsSafely() {
        val raw = "[SPOILER] [VANISH] Secret gift photo [VOICE:chipmunk]"
        val stripped = ChatUpgradeCatalog.stripSystemTags(raw)
        assertEquals("Secret gift photo", stripped)
        assertFalse(stripped.contains("[SPOILER]"))
        assertFalse(stripped.contains("[VANISH]"))
        assertFalse(stripped.contains("[VOICE:"))
    }

    @Test
    fun extractQrProfileHandleOrIdParsesAllDeepLinkFormats() {
        assertEquals("uid_abc123", extractQrProfileHandleOrId("socialindia://profile/uid_abc123"))
        assertEquals("rinku_bihari_", extractQrProfileHandleOrId("https://socialindia-2cdf0.web.app/?u=rinku_bihari_"))
        assertEquals("creator_99", extractQrProfileHandleOrId("@creator_99"))
        assertEquals("", extractQrProfileHandleOrId("   "))
    }
}

package com.example.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class ChatMessageEffect(val prefix: String, val title: String, val emoji: String, val colors: List<Color>) {
    HEARTS("[FX_HEARTS]", "Hearts", "💕", listOf(Color(0xFFEC4899), Color(0xFFF43F5E))),
    GIFT("[FX_GIFT]", "Gift Wrap", "🎁", listOf(Color(0xFF8B5CF6), Color(0xFFA855F7))),
    BLUE_WAVE("[FX_BLUE]", "Love Wave", "🌊", listOf(Color(0xFF0EA5E9), Color(0xFF2563EB))),
    FIRE("[FX_FIRE]", "Fire", "🔥", listOf(Color(0xFFF97316), Color(0xFFDC2626)));

    companion object {
        fun parse(raw: String): Pair<ChatMessageEffect?, String> {
            val match = entries.firstOrNull { raw.startsWith(it.prefix) }
            return if (match != null) {
                match to raw.removePrefix(match.prefix).trimStart()
            } else {
                null to raw
            }
        }
    }
}

/**
 * R3 Chat Effects magnifier picker showing 4 live gradient bubbles:
 * Hearts, Gift Wrap, Blue Wave, and Fire.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatMessageEffectsSheet(
    draftText: String,
    onDismiss: () -> Unit,
    onSendWithEffect: (ChatMessageEffect, String) -> Unit
) {
    val previewText = draftText.trim().ifBlank { "Tap to send" }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Tap to send message with effect",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            ChatMessageEffect.entries.forEach { fx ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.horizontalGradient(fx.colors))
                        .clickable {
                            onSendWithEffect(fx, previewText)
                            onDismiss()
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = fx.title,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = previewText,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2
                            )
                        }
                        Text(text = fx.emoji, fontSize = 26.sp)
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

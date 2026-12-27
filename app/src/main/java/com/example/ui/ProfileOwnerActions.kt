package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun RowScope.ProfileOwnerActions(
    ink: Color, card: Color, suggesting: Boolean,
    edit: () -> Unit, share: () -> Unit, scan: () -> Unit, discover: () -> Unit
) {
    OwnerButton(Modifier.weight(1f), SocialGlyphs.compose, "Edit profile", "Edit", ink, card, edit)
    OwnerButton(Modifier.weight(1f), SocialGlyphs.plane, "Share profile", "Share", ink, card, share)
    OwnerButton(Modifier.width(48.dp), SocialGlyphs.qr, "Scan Profile QR", null, ink, card, scan)
    OwnerButton(
        Modifier.width(48.dp), SocialGlyphs.addPerson, "Discover People", null,
        if (suggesting) MaterialTheme.colorScheme.primary else ink,
        if (suggesting) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else card,
        discover
    )
}

@Composable
private fun OwnerButton(
    modifier: Modifier, icon: ImageVector, label: String, short: String?,
    ink: Color, card: Color, action: () -> Unit
) {
    Surface(
        onClick = action, color = card, contentColor = ink,
        shape = RoundedCornerShape(13.dp), modifier = modifier.height(48.dp)
    ) {
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val scale = LocalDensity.current.fontScale
            val caption = when {
                short == null -> null
                maxWidth.value >= 38 + 86 * scale -> label
                maxWidth.value >= 34 + 42 * scale -> short
                else -> null
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, label, modifier = Modifier.size(if (caption == null) 22.dp else 17.dp))
                if (caption != null) {
                    Text(caption, fontSize = 13.sp, maxLines = 1,
                        modifier = Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

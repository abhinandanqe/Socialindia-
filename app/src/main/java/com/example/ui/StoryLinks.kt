package com.example.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.StorySticker
import java.net.URI
import java.util.Locale

internal fun storyLink(input: String): URI? {
    val value = input.trim()
    if (value.length !in 1..2048) return null
    if (value.any { it.isWhitespace() || Character.isISOControl(it) || Character.getType(it) == Character.FORMAT.toInt() }) {
        return null
    }
    val url = runCatching { URI(value) }.getOrNull() ?: return null
    val host = url.host ?: return null
    val validTld = host.substringAfterLast('.').let { tld ->
        tld.isNotEmpty() && tld.all { it.isLetter() }
    }
    val valid = url.scheme == "https" &&
        url.rawUserInfo == null &&
        url.rawAuthority == host &&
        host.contains('.') &&
        validTld &&
        !host.endsWith('.') &&
        !host.endsWith(".local", ignoreCase = true)
    return if (valid) url else null
}

internal fun storyGifAllowed(value: String): Boolean {
    val host = storyLink(value)?.host?.lowercase(Locale.ROOT) ?: return false
    return host.endsWith(".giphy.com") || host.endsWith(".tenor.com")
}

@Composable
internal fun LinkStickerEditor(
    onDismiss: () -> Unit,
    add: (String, String) -> Unit
) {
    var input by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    val link = storyLink(input)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(2048) },
                    label = { Text("https://example.com") },
                    supportingText = { Text(link?.host ?: "Enter the full HTTPS address") },
                    isError = input.isNotBlank() && link == null,
                    singleLine = true
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(36) },
                    label = { Text("Sticker text (optional)") },
                    singleLine = true
                )
                if (link != null) {
                    StoryLinkChip(
                        sticker = StorySticker(
                            type = "link",
                            question = label,
                            linkUrl = link.toString()
                        )
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (link != null) {
                        add(link.toASCIIString(), label.trim())
                    }
                },
                enabled = link != null
            ) {
                Text("Add sticker")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
internal fun StoryLinkChip(
    sticker: StorySticker,
    pause: ((Boolean) -> Unit)? = null
) {
    val link = remember(sticker.linkUrl) { storyLink(sticker.linkUrl) } ?: return
    val context = LocalContext.current
    var preview by remember(sticker.linkUrl) { mutableStateOf(false) }

    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .widthIn(max = 238.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(imageVector = Icons.Default.Link, contentDescription = null)
            Text(
                text = sticker.question.trim().take(36).ifBlank { link.host },
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    val shape = RoundedCornerShape(16.dp)
    val ink = Color(0xFF1438BB)
    if (pause == null) {
        Surface(
            shape = shape,
            color = Color.White,
            contentColor = ink,
            content = content
        )
    } else {
        Surface(
            onClick = { preview = true },
            shape = shape,
            color = Color.White,
            contentColor = ink,
            content = content
        )
    }

    if (preview) {
        DisposableEffect(Unit) {
            pause?.invoke(true)
            onDispose { pause?.invoke(false) }
        }
        AlertDialog(
            onDismissRequest = { preview = false },
            title = { Text("Open external link?") },
            text = {
                Column {
                    Text(link.host, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(link.toASCIIString(), maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        preview = false
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(link.toASCIIString()))
                                    .addCategory(Intent.CATEGORY_BROWSABLE)
                            )
                        }.onFailure {
                            Toast.makeText(context, "Couldn’t open this link", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Open")
                }
            },
            dismissButton = {
                TextButton(onClick = { preview = false }) {
                    Text("Stay here")
                }
            }
        )
    }
}

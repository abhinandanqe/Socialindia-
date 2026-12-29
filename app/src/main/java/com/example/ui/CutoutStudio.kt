package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.model.UserNote
import com.example.utils.MediaResolver
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.max

fun boundedImage(ctx: Context, uri: Uri, limit: Int = 1280): Bitmap {
    val options = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        inSampleSize = 1
    }
    requireNotNull(ctx.contentResolver.openInputStream(uri)) { "Unable to open image stream" }.use { input ->
        BitmapFactory.decodeStream(input, null, options)
    }
    require(options.outWidth > 0 && options.outHeight > 0)
    while (max(options.outWidth, options.outHeight) / options.inSampleSize > limit) {
        options.inSampleSize *= 2
    }
    options.inJustDecodeBounds = false
    val raw = requireNotNull(ctx.contentResolver.openInputStream(uri)) { "Unable to open image stream" }.use { input ->
        BitmapFactory.decodeStream(input, null, options)
    } ?: error("Bad image")

    val angle = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            when (ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }
    }.getOrNull() ?: 0f

    if (angle == 0f) return raw
    val matrix = Matrix().apply { postRotate(angle) }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
}

fun greenAlpha(pixel: Int, threshold: Int): Float {
    val excess = ((pixel shr 8) and 255) - max((pixel shr 16) and 255, pixel and 255)
    return (((threshold + 25) - excess) / 25f).coerceIn(0f, 1f)
}

fun composite(fg: Int, bg: Int?, a: Float): Int {
    val alpha = (a.coerceIn(0f, 1f) * (fg ushr 24)) / 255f
    if (bg == null) {
        return (((255f * alpha + 0.5f).toInt()) shl 24) or (fg and 0xFFFFFF)
    }
    fun channel(shift: Int): Int {
        val blended = (((fg shr shift) and 255) * alpha) + (((bg shr shift) and 255) * (1f - alpha))
        return ((blended + 0.5f).toInt()) shl shift
    }
    return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
}

private suspend fun renderPhoto(
    ctx: Context,
    source: Uri,
    back: Uri?,
    ai: Boolean,
    threshold: Int
): Uri = withContext(Dispatchers.Default) {
    val image = boundedImage(ctx, source)
    val w = image.width
    val h = image.height
    val pixels = IntArray(w * h)
    image.getPixels(pixels, 0, w, 0, 0, w, h)

    val background: IntArray? = if (back != null) {
        val bgBmp = boundedImage(ctx, back)
        val scale = max(w.toDouble() / bgBmp.width.toDouble(), h.toDouble() / bgBmp.height.toDouble())
        val scaled = Bitmap.createScaledBitmap(
            bgBmp,
            ceil(bgBmp.width * scale).toInt().coerceAtMost(w * 4),
            ceil(bgBmp.height * scale).toInt().coerceAtMost(h * 4),
            true
        )
        IntArray(w * h).also { arr ->
            scaled.getPixels(arr, 0, w, (scaled.width - w) / 2, (scaled.height - h) / 2, w, h)
        }
    } else {
        null
    }

    val mask = if (ai) {
        val segmenter = Segmentation.getClient(
            SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build()
        )
        try {
            val out = segmenter.process(InputImage.fromBitmap(image, 0)).await()
            check(out.width == w && out.height == h)
            out.buffer.rewind()
            out.buffer.asFloatBuffer()
        } finally {
            segmenter.close()
        }
    } else {
        null
    }

    for (i in pixels.indices) {
        val alpha = if (mask != null) {
            (mask.get(i) - 0.15f) / 0.7f
        } else {
            greenAlpha(pixels[i], threshold)
        }
        pixels[i] = composite(pixels[i], background?.get(i), alpha)
    }

    val file = File.createTempFile("cutout_", ".png", ctx.cacheDir)
    FileOutputStream(file).use { out ->
        check(Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out))
    }
    Uri.fromFile(file)
}

@Composable
fun CutoutStudio(source: Uri, apply: (Uri) -> Unit) {
    var open by remember(source) { mutableStateOf(false) }
    TextButton(onClick = { open = true }) {
        Text("Change background")
    }
    if (!open) return

    val ctx = LocalContext.current
    var ai by remember { mutableStateOf(true) }
    var back by remember { mutableStateOf<Uri?>(null) }
    var threshold by remember { mutableFloatStateOf(42f) }
    var output by remember(ai, back, threshold, source) { mutableStateOf<Uri?>(null) }
    val (busy, run) = rememberAction()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) back = uri
    }

    ToolWindow(title = "Photo background", onDismiss = { open = false }) {
        AsyncImage(
            model = output ?: source,
            contentDescription = "Preview",
            modifier = Modifier
                .height(212.dp)
                .fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.Start) {
            FilterChip(
                selected = ai,
                onClick = { ai = true },
                label = { Text("Smart cutout") },
                enabled = !busy
            )
            Spacer(modifier = Modifier.width(6.dp))
            FilterChip(
                selected = !ai,
                onClick = { ai = false },
                label = { Text("Green screen") },
                enabled = !busy
            )
        }
        if (!ai) {
            Slider(
                value = threshold,
                onValueChange = { threshold = it },
                enabled = !busy,
                valueRange = 0f..160f
            )
        }
        TextButton(
            onClick = {
                if (back != null) back = null else picker.launch("image/*")
            },
            enabled = !busy
        ) {
            Text(if (back == null) "Choose a background" else "Remove background photo")
        }
        Text("On device • PNG up to 1280 px. Leave the background empty for transparency.")
        if (busy) {
            LinearProgressIndicator()
        }
        Button(
            onClick = {
                val rendered = output
                if (rendered == null) {
                    run {
                        output = renderPhoto(ctx, source, back, ai, threshold.toInt())
                    }
                } else {
                    apply(rendered)
                    open = false
                }
            },
            enabled = !busy
        ) {
            Text(if (output == null) "Preview" else "Use photo")
        }
    }
}

fun validNoteClip(duration: Long, bytes: Long): Boolean {
    return duration in 1L..15000L && bytes in 1L..20971520L
}

@Composable
fun NoteClipPicker(
    clip: Uri?,
    saved: Boolean,
    enabled: Boolean,
    change: (Uri?) -> Unit
) {
    val ctx = LocalContext.current
    val (checking, run) = rememberAction()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            run {
                val valid = withContext(Dispatchers.IO) {
                    val metadata = MediaMetadataRetriever()
                    try {
                        metadata.setDataSource(ctx, uri)
                        val length = ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                            afd.length
                        } ?: -1L
                        val duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: -1L
                        metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes" &&
                            validNoteClip(duration, length)
                    } finally {
                        metadata.release()
                    }
                }
                if (valid) {
                    change(uri)
                } else {
                    ctx.notice("Use a local video up to 15 seconds and 20 MB")
                }
            }
        }
    }
    TextButton(
        onClick = {
            if (clip != null || saved) {
                change(null)
            } else {
                picker.launch("video/*")
            }
        },
        enabled = enabled && !checking
    ) {
        Text(if (clip != null || saved) "Remove video" else "Add video • 15 s")
    }
    if (clip != null) {
        Text("Only share non-sensitive media. A Drive link may be forwarded and outlive the Note.")
    }
}

@Composable
fun ViewNoteClip(note: UserNote) {
    if (note.clipId.isBlank() || note.expiresAt <= System.currentTimeMillis()) return
    val ctx = LocalContext.current
    val (busy, run) = rememberAction()
    var url by remember(note.clipId) { mutableStateOf("") }

    TextButton(
        onClick = {
            run {
                val data = service151("readClip", "id" to note.clipId)
                url = MediaResolver.resolveVideoUrl(data["url"] as? String)
                if (url.isBlank()) {
                    ctx.notice("Video unavailable")
                }
            }
        },
        enabled = !busy
    ) {
        Text("Watch note video")
    }

    if (url.isNotBlank()) {
        ToolWindow(title = "Video note", onDismiss = { url = "" }) {
            val player = remember(url) {
                ExoPlayer.Builder(ctx).build().apply {
                    setMediaItem(MediaItem.fromUri(url))
                    prepare()
                    playWhenReady = true
                }
            }
            DisposableEffect(player) {
                onDispose {
                    player.release()
                }
            }
            AndroidView(
                factory = { context ->
                    PlayerView(context).apply {
                        this.player = player
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
            )
        }
    }
}

package com.example.ui.editor

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToLong

internal fun EditorClip.needsVideoExport(): Boolean {
    return trimStartFraction != 0f ||
        trimEndFraction != 1f ||
        isReversed ||
        speed != 1f ||
        isMuted ||
        volume != 1f ||
        rotationDeg != 0f ||
        flipHorizontal ||
        flipVertical
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun EditorClip.exportItem(sourceMs: Long): EditedMediaItem {
    require(!isReversed) { "Reverse is preview only. Turn off Reverse before exporting." }
    require(speed in 0.3f..3.0f && volume in 0f..1f && rotationDeg.isFinite()) {
        "Invalid clip settings"
    }
    require(sourceMs > 0L && trimStartFraction in 0f..1f && trimEndFraction in 0f..1f) {
        "Check the video duration and trim points."
    }

    val start = (sourceMs.toDouble() * trimStartFraction.toDouble()).roundToLong()
    val end = (sourceMs.toDouble() * trimEndFraction.toDouble()).roundToLong()
    require(end > start) { "Choose a longer clip." }

    val media = MediaItem.Builder().setUri(uriString)
    if (start > 0L || end < sourceMs) {
        media.setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(start)
                .setEndPositionMs(end)
                .build()
        )
    }

    val muted = isMuted || volume == 0f
    val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
    val videoEffects = mutableListOf<androidx.media3.common.Effect>()

    if (speed != 1f) {
        if (!muted) {
            audioProcessors += SonicAudioProcessor().apply { setSpeed(speed) }
        }
        videoEffects += SpeedChangeEffect(speed)
    }
    if (!muted && volume != 1f) {
        val mixer = ChannelMixingAudioProcessor()
        for (ch in 1..2) {
            mixer.putChannelMixingMatrix(ChannelMixingMatrix.create(ch, ch).scaleBy(volume))
        }
        audioProcessors += mixer
    }
    if (flipHorizontal || flipVertical || rotationDeg != 0f) {
        videoEffects += ScaleAndRotateTransformation.Builder()
            .setScale(if (flipHorizontal) -1f else 1f, if (flipVertical) -1f else 1f)
            .setRotationDegrees(-rotationDeg)
            .build()
    }

    return EditedMediaItem.Builder(media.build())
        .setRemoveAudio(muted)
        .setEffects(Effects(audioProcessors, videoEffects))
        .build()
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal suspend fun exportVideoClip(
    context: Context,
    clip: EditorClip,
    output: File
) {
    val duration = withContext(Dispatchers.IO) {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(context, Uri.parse(clip.uriString))
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: error("Could not read source video duration.")
        } finally {
            reader.release()
        }
    }

    val item = clip.exportItem(duration)
    withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine<Unit> { cont ->
            val transformer = Transformer.Builder(context.applicationContext)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (cont.isActive) cont.resumeWithException(exportException)
                    }
                })
                .build()

            cont.invokeOnCancellation {
                Handler(Looper.getMainLooper()).post {
                    try {
                        transformer.cancel()
                    } finally {
                        output.delete()
                    }
                }
            }

            if (cont.isActive) {
                transformer.start(item, output.absolutePath)
            }
        }
    }

    check(output.length() > 0L) { "No video was exported. Try another clip." }
}

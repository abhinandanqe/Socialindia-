package com.example.ui.chat

import android.content.Context
import android.graphics.*
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.*
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.*
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal fun safeProfileQr(raw: String): String? =
    Regex("socialindia://profile/([A-Za-z0-9_-]{1,128})").matchEntire(raw)?.groupValues?.get(1)

internal fun readProfileQr(bitmap: Bitmap): String? {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
    return runCatching { safeProfileQr(QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text) }.getOrNull()
}

internal fun loopOrder(count: Int): List<Int> {
    require(count in 2..30)
    return (0 until count).toList() + (count - 2 downTo 1)
}

internal fun centerCrop(source: Bitmap, w: Int, h: Int): Bitmap {
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val ratio = maxOf(w.toFloat() / source.width, h.toFloat() / source.height)
    val x = (w - ratio * source.width) / 2f
    val y = (h - ratio * source.height) / 2f
    Canvas(out).drawBitmap(source, null, RectF(x,y,w-x,h-y), Paint(Paint.FILTER_BITMAP_FLAG))
    return out
}

internal fun montage(frames: List<Bitmap>): Bitmap {
    require(frames.size == 4)
    val out = Bitmap.createBitmap(960, 1280, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    frames.forEachIndexed { i, tile ->
        val x = 480 * (i % 2)
        val y = 640 * (i / 2)
        canvas.drawBitmap(tile, null, Rect(x,y,x+480,y+640), Paint(Paint.FILTER_BITMAP_FLAG))
    }
    return out
}

internal fun gradientCard(text: String, colors: IntArray): Bitmap {
    val card = Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
    val canvas = Canvas(card)
    val fill = Paint().apply { shader = LinearGradient(0f,0f,720f,1280f,colors,null,Shader.TileMode.CLAMP) }
    canvas.drawRect(0f,0f,720f,1280f,fill)
    val paint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 62f }
    fun layout() = android.text.StaticLayout.Builder.obtain(text,0,text.length,paint,600)
        .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).build()
    var lines = layout()
    while (lines.height > 1160 && paint.textSize > 16f) {
        paint.textSize -= 2f
        lines = layout()
    }
    require(lines.height <= 1160)
    canvas.translate(60f,(1280-lines.height)/2f)
    lines.draw(canvas)
    return card
}

internal fun writePhoto(context: Context, bitmap: Bitmap): File {
    val file = File.createTempFile("camera_",".jpg",context.cacheDir)
    try {
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,93,it)) }
        return file
    } catch (e: Exception) {
        file.delete()
        throw e
    } finally { bitmap.recycle() }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal suspend fun exportLoop(context: Context, frames: List<File>): File = withContext(Dispatchers.Main.immediate) {
    val clips = loopOrder(frames.size).map { i ->
        val media = MediaItem.Builder().setUri(Uri.fromFile(frames[i]))
            .setMimeType(MimeTypes.IMAGE_JPEG).setImageDurationMs(100L).build()
        EditedMediaItem.Builder(media).setRemoveAudio(true).setFrameRate(10).build()
    }
    val composition = Composition.Builder(EditedMediaItemSequence.Builder(clips).build()).build()
    val output = File(context.cacheDir, "loop_${java.util.UUID.randomUUID()}.mp4")
    suspendCancellableCoroutine { result ->
        val transformer = Transformer.Builder(context.applicationContext).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                if (result.isActive) result.resume(output)
            }
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                output.delete()
                if (result.isActive) result.resumeWithException(exportException)
            }
        }).build()
        result.invokeOnCancellation {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                transformer.cancel()
                output.delete()
            }
        }
        transformer.start(composition, output.absolutePath)
    }
}

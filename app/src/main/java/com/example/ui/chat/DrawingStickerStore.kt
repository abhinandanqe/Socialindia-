package com.example.ui.chat

import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.UUID

/** Account-scoped, local PNGs. Saving a drawing does not publish it. */
internal class DrawingStickerStore(root: File, uid: String) {
    init { require(uid.isNotBlank()) }

    private val folder = File(root, "drawing-stickers/" +
        Base64.getUrlEncoder().withoutPadding().encodeToString(uid.toByteArray()))

    fun list(): List<File> = folder.listFiles().orEmpty()
        .filter { it.isFile && it.extension == "png" }
        .sortedByDescending { it.lastModified() }

    fun save(source: File): File {
        if (source.length() == 0L) throw IOException("Empty drawing")
        if (!folder.mkdirs() && !folder.isDirectory) throw IOException("Cannot open sticker storage")
        val temp = File.createTempFile("drawing", ".tmp", folder)
        try {
            source.copyTo(temp, overwrite = true)
            val target = File(folder, "${UUID.randomUUID()}.png")
            if (!temp.renameTo(target)) throw IOException("Cannot save sticker")
            return target
        } finally {
            temp.delete()
        }
    }
}

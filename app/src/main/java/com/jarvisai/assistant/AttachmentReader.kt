package com.jarvisai.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import java.io.ByteArrayOutputStream

data class JarvisAttachment(
    val displayName: String,
    val mimeType: String,
    val imageBase64: String? = null,
    val extractedText: String? = null,
    val note: String? = null
)

object AttachmentReader {
    fun read(context: Context, uri: Uri): JarvisAttachment {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val name = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: "attachment"
        val lower = name.lowercase()

        if (mime.startsWith("image/")) {
            val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: throw IllegalArgumentException("Could not open this image.")
            return JarvisAttachment(name, mime, imageBase64 = encodeScaled(bitmap))
        }

        if (mime.startsWith("video/")) {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: throw IllegalArgumentException("Could not read a video preview frame.")
                JarvisAttachment(name, mime, imageBase64 = encodeScaled(frame),
                    note = "JARVIS is analyzing a preview frame from the video, not the full video or its audio.")
            } finally { retriever.release() }
        }

        if (mime == "application/pdf" || lower.endsWith(".pdf")) {
            val descriptor = resolver.openFileDescriptor(uri, "r")
                ?: throw IllegalArgumentException("Could not open this PDF.")
            descriptor.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount == 0) throw IllegalArgumentException("This PDF has no pages.")
                    renderer.openPage(0).use { page ->
                        val scale = minOf(1f, 1400f / maxOf(page.width, page.height))
                        val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                            (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        return JarvisAttachment(name, mime, imageBase64 = encodeScaled(bitmap),
                            note = "Only the first page of this PDF is attached for visual analysis.")
                    }
                }
            }
        }

        if (mime.startsWith("text/") || lower.endsWith(".txt") || lower.endsWith(".md") ||
            lower.endsWith(".csv") || lower.endsWith(".json") || lower.endsWith(".xml")) {
            val text = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(60000) }
                ?: throw IllegalArgumentException("Could not read this text file.")
            return JarvisAttachment(name, mime, extractedText = text)
        }

        return JarvisAttachment(name, mime,
            note = "This file type can be selected and shown in chat, but JARVIS cannot extract its contents yet.")
    }

    private fun encodeScaled(source: Bitmap): String {
        val maxDimension = 1280f
        val scale = minOf(1f, maxDimension / maxOf(source.width, source.height))
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(source,
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1), true) else source
        val output = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, output)
        if (scaled !== source) scaled.recycle()
        source.recycle()
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }
}

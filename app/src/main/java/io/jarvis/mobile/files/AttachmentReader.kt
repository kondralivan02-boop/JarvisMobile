package io.jarvis.mobile.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream

class AttachmentReader(private val context: Context) {

    sealed interface Attachment {
        val name: String
        val mimeType: String

        data class Text(
            override val name: String,
            override val mimeType: String,
            val text: String
        ) : Attachment

        data class Image(
            override val name: String,
            override val mimeType: String,
            val dataUrl: String
        ) : Attachment
    }

    fun read(uri: Uri): Attachment {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri).orEmpty().lowercase()
        val name = displayName(uri)

        return when {
            mime.startsWith("image/") -> readImage(uri, name)
            isTextMime(mime, name) -> readText(uri, name, mime)
            else -> error(
                "Unsupported attachment type: " +
                    mime.ifBlank { name }
            )
        }
    }

    private fun readText(
        uri: Uri,
        name: String,
        mime: String
    ): Attachment.Text {
        val bytes = context.contentResolver
            .openInputStream(uri)
            ?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0

                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break

                    total += read
                    require(total <= MAX_TEXT_BYTES) {
                        "Text file is larger than " +
                            (MAX_TEXT_BYTES / 1024) +
                            " KB"
                    }
                    out.write(buffer, 0, read)
                }

                out.toByteArray()
            }
            ?: error("Cannot open selected file")

        val text = bytes.toString(Charsets.UTF_8)
        require(text.isNotBlank()) {
            "Selected text file is empty"
        }

        return Attachment.Text(
            name = name,
            mimeType = mime.ifBlank { "text/plain" },
            text = text
        )
    }

    private fun readImage(
        uri: Uri,
        name: String
    ): Attachment.Image {
        val resolver = context.contentResolver

        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }

        resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(
                input,
                null,
                bounds
            )
        } ?: error("Cannot open selected image")

        require(
            bounds.outWidth > 0 &&
                bounds.outHeight > 0
        ) {
            "Selected image has invalid dimensions"
        }

        var sampleSize = 1
        while (
            bounds.outWidth / sampleSize >
                MAX_DECODE_DIMENSION ||
            bounds.outHeight / sampleSize >
                MAX_DECODE_DIMENSION
        ) {
            sampleSize *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }

        val bitmap = resolver
            .openInputStream(uri)
            ?.use { input ->
                BitmapFactory.decodeStream(
                    input,
                    null,
                    options
                )
            }
            ?: error("Cannot decode selected image")

        val largest = maxOf(
            bitmap.width,
            bitmap.height
        )

        val scaled = if (
            largest > MAX_IMAGE_DIMENSION
        ) {
            val ratio =
                MAX_IMAGE_DIMENSION.toDouble() /
                    largest.toDouble()

            val targetWidth = (
                bitmap.width * ratio
                ).toInt().coerceAtLeast(1)

            val targetHeight = (
                bitmap.height * ratio
                ).toInt().coerceAtLeast(1)

            Bitmap.createScaledBitmap(
                bitmap,
                targetWidth,
                targetHeight,
                true
            )
        } else {
            bitmap
        }

        return try {
            val bytes = ByteArrayOutputStream()
                .use { output ->
                    scaled.compress(
                        Bitmap.CompressFormat.JPEG,
                        JPEG_QUALITY,
                        output
                    )
                    output.toByteArray()
                }

            require(
                bytes.size <= MAX_IMAGE_BYTES
            ) {
                "Processed image is larger than " +
                    (
                        MAX_IMAGE_BYTES /
                            (1024 * 1024)
                        ) +
                    " MB"
            }

            Attachment.Image(
                name = name,
                mimeType = "image/jpeg",
                dataUrl =
                    "data:image/jpeg;base64," +
                        Base64.encodeToString(
                            bytes,
                            Base64.NO_WRAP
                        )
            )
        } finally {
            if (scaled !== bitmap) {
                scaled.recycle()
            }
            bitmap.recycle()
        }
    }

    private fun displayName(
        uri: Uri
    ): String {
        context.contentResolver.query(
            uri,
            arrayOf(
                OpenableColumns.DISPLAY_NAME
            ),
            null,
            null,
            null
        )?.use { cursor ->
            val index = cursor.getColumnIndex(
                OpenableColumns.DISPLAY_NAME
            )
            if (
                index >= 0 &&
                cursor.moveToFirst()
            ) {
                return cursor.getString(index)
                    ?.takeIf {
                        it.isNotBlank()
                    }
                    ?: "attachment"
            }
        }

        return uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.takeIf {
                it.isNotBlank()
            }
            ?: "attachment"
    }

    private fun isTextMime(
        mime: String,
        name: String
    ): Boolean {
        if (mime.startsWith("text/")) {
            return true
        }

        if (
            mime in setOf(
                "application/json",
                "application/xml",
                "application/javascript"
            )
        ) {
            return true
        }

        return name.substringAfterLast(
            '.',
            ""
        ).lowercase() in TEXT_EXTENSIONS
    }

    companion object {
        private const val MAX_TEXT_BYTES =
            768 * 1024
        private const val MAX_IMAGE_BYTES =
            6 * 1024 * 1024
        private const val MAX_DECODE_DIMENSION = 2048
        private const val MAX_IMAGE_DIMENSION = 1600
        private const val JPEG_QUALITY = 85

        private val TEXT_EXTENSIONS = setOf(
            "txt",
            "md",
            "json",
            "xml",
            "csv",
            "log",
            "yaml",
            "yml",
            "kt",
            "java",
            "py",
            "js",
            "ts",
            "html",
            "css"
        )
    }
}

package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LoadedPdfDocument(
    val fileName: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val bytes: ByteArray,
    val previewBitmap: Bitmap?
)

object PdfHelper {
    private const val MAX_PDF_BYTES = 18 * 1024 * 1024L // Stay safely under Gemini 20MB inline limit

    suspend fun loadPdfFromUri(context: Context, uri: Uri): Result<LoadedPdfDocument> =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                var fileName = "study_notes.pdf"
                var queriedSize = -1L

                resolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIndex >= 0) {
                            fileName = cursor.getString(nameIndex) ?: fileName
                        }
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                            queriedSize = cursor.getLong(sizeIndex)
                        }
                    }
                }

                if (queriedSize > MAX_PDF_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("PDF exceeds 18 MB limit. Please upload a smaller file.")
                    )
                }

                val bytes = resolver.openInputStream(uri)?.use { input ->
                    input.readBytes()
                } ?: return@withContext Result.failure(
                    IllegalStateException("Unable to open the selected PDF file.")
                )

                if (bytes.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Selected PDF file is empty.")
                    )
                }

                if (bytes.size > MAX_PDF_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("PDF exceeds 18 MB limit. Please upload a smaller file.")
                    )
                }

                var pageCount = 1
                var previewBitmap: Bitmap? = null

                resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pageCount = renderer.pageCount.coerceAtLeast(1)
                        if (renderer.pageCount > 0) {
                            renderer.openPage(0).use { page ->
                                val targetWidth = 480
                                val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                                val targetHeight = (page.height * scale).toInt().coerceIn(200, 720)
                                val bitmap = Bitmap.createBitmap(
                                    targetWidth,
                                    targetHeight,
                                    Bitmap.Config.ARGB_8888
                                )
                                bitmap.eraseColor(Color.WHITE)
                                page.render(
                                    bitmap,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                )
                                previewBitmap = bitmap
                            }
                        }
                    }
                }

                Result.success(
                    LoadedPdfDocument(
                        fileName = fileName,
                        sizeBytes = bytes.size.toLong(),
                        pageCount = pageCount,
                        bytes = bytes,
                        previewBitmap = previewBitmap
                    )
                )
            } catch (e: SecurityException) {
                Result.failure(IllegalStateException("Permission denied while reading PDF.", e))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}

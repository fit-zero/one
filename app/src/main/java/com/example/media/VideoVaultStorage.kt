package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class LocalVideoInspection(
    val sourceFile: File,
    val thumbnailFile: File?,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long
)

class VideoVaultStorage(private val context: Context) {

    private val vaultRoot: File
        get() = File(context.filesDir, "video_vault").apply {
            if (!exists()) mkdirs()
        }

    fun videoDir(videoId: String): File =
        File(vaultRoot, videoId).apply {
            if (!exists()) mkdirs()
        }

    fun variantOutputFile(videoId: String, resolutionLabel: String): File =
        File(videoDir(videoId), "$resolutionLabel.mp4")

    fun thumbnailFile(videoId: String): File =
        File(videoDir(videoId), "thumb.jpg")

    suspend fun importAndInspect(
        sourceUri: Uri,
        videoId: String,
        extension: String
    ): LocalVideoInspection = withContext(Dispatchers.IO) {
        val dir = videoDir(videoId)
        val safeExt = extension.replace(Regex("[^a-zA-Z0-9]"), "").ifBlank { "mp4" }
        val destFile = File(dir, "source.$safeExt")

        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        } ?: throw IllegalStateException("ไม่สามารถเปิดอ่านไฟล์วิดีโอที่เลือกได้")

        val sizeBytes = destFile.length()
        var durationMs = 0L
        var width = 0
        var height = 0
        var thumbOut: File? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(destFile.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0

            val frameTimeUs = if (durationMs > 2000L) 1_000_000L else 0L
            val bitmap = retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (bitmap != null) {
                val thumb = thumbnailFile(videoId)
                FileOutputStream(thumb).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                bitmap.recycle()
                thumbOut = thumb
            }
        } catch (_: Exception) {
            // Non-fatal: some exotic containers still transcode via Media3 even if MediaMetadataRetriever skips thumbnail
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        LocalVideoInspection(
            sourceFile = destFile,
            thumbnailFile = thumbOut,
            durationMs = durationMs,
            width = width,
            height = height,
            sizeBytes = sizeBytes
        )
    }

    suspend fun deleteVideoFiles(videoId: String) = withContext(Dispatchers.IO) {
        val dir = File(vaultRoot, videoId)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
    }

    suspend fun totalVaultBytes(): Long = withContext(Dispatchers.IO) {
        vaultRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}

package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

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

    suspend fun saveVideoToDownloads(
        title: String,
        extension: String,
        mimeType: String,
        localFile: File?,
        remoteUrl: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val safeTitle = title.replace(Regex("[^a-zA-Z0-9ก-๙ _\\-]"), "").trim()
                .ifBlank { "StreamVault_Video" }.take(60)
            val safeExt = extension.replace(Regex("[^a-zA-Z0-9]"), "").ifBlank { "mp4" }
            val fileName = "${safeTitle}_${System.currentTimeMillis() % 10000}.$safeExt"

            val copyInto: (java.io.OutputStream) -> Unit = { out ->
                when {
                    localFile != null && localFile.exists() && localFile.length() > 0L -> {
                        FileInputStream(localFile).use { input ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                        }
                    }
                    !remoteUrl.isNullOrBlank() && remoteUrl.startsWith("https://") -> {
                        val conn = (URL(remoteUrl).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 15_000
                            readTimeout = 30_000
                        }
                        try {
                            conn.inputStream.use { input ->
                                input.copyTo(out, bufferSize = 64 * 1024)
                            }
                        } finally {
                            conn.disconnect()
                        }
                    }
                    else -> throw IllegalStateException("ไม่พบไฟล์หรือลิงก์ต้นทางสำหรับดาวน์โหลด")
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType.ifBlank { "video/mp4" })
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/StreamVault")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("ไม่สามารถสร้างไฟล์ในโฟลเดอร์ดาวน์โหลดได้")
                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        copyInto(out)
                    } ?: throw IllegalStateException("ไม่สามารถเขียนข้อมูลลงโฟลเดอร์ดาวน์โหลดได้")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                } catch (e: Exception) {
                    resolver.delete(itemUri, null, null)
                    throw e
                }
                Result.success("บันทึกไฟล์ $fileName ลงใน Downloads/StreamVault แล้ว")
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "downloads").apply { mkdirs() }
                val dest = File(dir, fileName)
                FileOutputStream(dest).use { out -> copyInto(out) }
                Result.success("บันทึกไฟล์ $fileName แล้ว")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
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

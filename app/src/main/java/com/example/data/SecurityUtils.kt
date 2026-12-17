package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

data class ValidatedVideoFile(
    val displayName: String,
    val titleWithoutExt: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long
)

sealed interface VideoValidationResult {
    data class Valid(val file: ValidatedVideoFile) : VideoValidationResult
    data class Invalid(val reasonTh: String) : VideoValidationResult
}

object SecurityUtils {

    private val SHARE_CHARSET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray()
    private val secureRandom = SecureRandom()

    private val SUPPORTED_VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "mov", "avi", "webm", "flv", "wmv",
        "m4v", "3gp", "3g2", "ts", "mts", "m2ts", "ogv", "mpg", "mpeg", "vob"
    )

    fun generateShareCode(length: Int = 8): String {
        val sb = StringBuilder("SV")
        repeat((length - 2).coerceAtLeast(4)) {
            sb.append(SHARE_CHARSET[secureRandom.nextInt(SHARE_CHARSET.size)])
        }
        return sb.toString()
    }

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashPassword(password: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest("$salt:$password".toByteArray(Charsets.UTF_8))
        return hashBytes.joinToString("") { "%02x".format(it) }
    }

    fun verifyPassword(password: String, salt: String, expectedHash: String): Boolean {
        if (salt.isBlank() || expectedHash.isBlank()) return false
        return MessageDigest.isEqual(
            hashPassword(password, salt).toByteArray(Charsets.UTF_8),
            expectedHash.toByteArray(Charsets.UTF_8)
        )
    }

    fun extractShareCode(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""
        val cleaned = trimmed.substringBefore("?").substringBefore("#").trimEnd('/')
        val segment = if (cleaned.contains("/")) cleaned.substringAfterLast("/") else cleaned
        return segment.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "")
    }

    fun validateVideoOnly(context: Context, uri: Uri): VideoValidationResult {
        val resolver = context.contentResolver
        var rawMime = resolver.getType(uri)?.lowercase(Locale.ROOT)
        var fileName = "video_${System.currentTimeMillis()}.mp4"
        var sizeBytes = 0L

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }

        val rawExt = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            .ifBlank {
                rawMime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }?.lowercase(Locale.ROOT)
                    ?: ""
            }

        if (rawMime == null || rawMime == "application/octet-stream") {
            rawMime = if (rawExt in SUPPORTED_VIDEO_EXTENSIONS) {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(rawExt)?.lowercase(Locale.ROOT)
                    ?: "video/$rawExt"
            } else {
                rawMime
            }
        }

        val isVideoMime = rawMime?.startsWith("video/") == true
        val isKnownVideoExt = rawExt in SUPPORTED_VIDEO_EXTENSIONS

        if (!isVideoMime && !isKnownVideoExt) {
            return VideoValidationResult.Invalid(
                "ระบบรองรับเฉพาะไฟล์วิดีโอเท่านั้น (ไฟล์ที่เลือกคือ ${rawMime ?: "ไม่ทราบชนิด"})"
            )
        }

        val normalizedExt = rawExt.ifBlank { "mp4" }.take(16)
        val normalizedMime = (if (isVideoMime) rawMime else "video/$normalizedExt")!!
            .take(80)
        val baseTitle = fileName.substringBeforeLast('.').ifBlank { "วิดีโอใหม่" }.take(100)

        return VideoValidationResult.Valid(
            ValidatedVideoFile(
                displayName = fileName,
                titleWithoutExt = baseTitle,
                extension = normalizedExt,
                mimeType = normalizedMime,
                sizeBytes = sizeBytes
            )
        )
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "00:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}

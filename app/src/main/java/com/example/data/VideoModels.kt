package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class VideoResolution(
    val label: String,
    val targetHeight: Int,
    val targetBitrateKbps: Int,
    val badgeTitle: String
) {
    P360("360p", 360, 800, "360p SD"),
    P480("480p", 480, 1400, "480p SD"),
    P720("720p", 720, 2500, "720p HD"),
    P1080("1080p", 1080, 5000, "1080p FHD");

    companion object {
        fun fromLabel(raw: String?): VideoResolution =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) } ?: P720
    }
}

enum class AccessMode(
    val code: String,
    val titleTh: String,
    val descriptionTh: String
) {
    PRIVATE(
        code = "PRIVATE",
        titleTh = "ส่วนตัว",
        descriptionTh = "เปิดดูได้เฉพาะบัญชีเจ้าของเท่านั้น"
    ),
    RESTRICTED(
        code = "RESTRICTED",
        titleTh = "เฉพาะบัญชีที่อนุญาต",
        descriptionTh = "เฉพาะอีเมล Google ที่ระบุไว้ในรายการ"
    ),
    UNLISTED(
        code = "UNLISTED",
        titleTh = "เฉพาะผู้มีลิงก์",
        descriptionTh = "ซ่อนจากฟีดรวม เปิดดูได้เฉพาะผู้มีลิงก์หรือรหัสแชร์"
    ),
    PUBLIC(
        code = "PUBLIC",
        titleTh = "สาธารณะ",
        descriptionTh = "แสดงในหน้าค้นหาสาธารณะของแอปและดูผ่านลิงก์ได้"
    );

    companion object {
        fun fromCode(raw: String?): AccessMode =
            entries.firstOrNull { it.code == raw } ?: PRIVATE
    }
}

enum class VideoSourceType(val code: String) {
    LOCAL_VAULT("LOCAL_VAULT"),
    REMOTE_STREAM("REMOTE_STREAM");

    companion object {
        fun fromCode(raw: String?): VideoSourceType =
            entries.firstOrNull { it.code == raw } ?: LOCAL_VAULT
    }
}

enum class TranscodeStatus(val code: String, val labelTh: String) {
    QUEUED("QUEUED", "รอคิวประมวลผล"),
    PROCESSING("PROCESSING", "กำลังแปลงไฟล์เบื้องหลัง"),
    COMPLETED("COMPLETED", "พร้อมสตรีม 360p–1080p"),
    PARTIAL("PARTIAL", "พร้อมสตรีมบางความละเอียด");

    companion object {
        fun fromCode(raw: String?): TranscodeStatus =
            entries.firstOrNull { it.code == raw } ?: QUEUED
    }
}

enum class VariantStatus(val code: String, val labelTh: String) {
    PENDING("PENDING", "รอดำเนินการ"),
    PROCESSING("PROCESSING", "กำลังแปลงไฟล์"),
    READY("READY", "พร้อมสตรีม"),
    FAILED("FAILED", "ไม่สำเร็จ");

    companion object {
        fun fromCode(raw: String?): VariantStatus =
            entries.firstOrNull { it.code == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class VideoVariant(
    val status: String = VariantStatus.PENDING.code,
    val width: Long = 0L,
    val height: Long = 0L,
    val sizeBytes: Long = 0L,
    val bitrateKbps: Long = 0L,
    val localPath: String? = null,
    val streamUrl: String? = null
) {
    val parsedStatus: VariantStatus
        get() = VariantStatus.fromCode(status)

    fun toMap(): Map<String, Any> =
        mapOf(
            "status" to status,
            "width" to width,
            "height" to height,
            "sizeBytes" to sizeBytes,
            "bitrateKbps" to bitrateKbps,
            "localPath" to localPath,
            "streamUrl" to streamUrl
        ).filterValues { it != null } as Map<String, Any>
}

@Keep
@IgnoreExtraProperties
data class VideoAsset(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerEmail: String = "",
    val ownerName: String = "",
    val title: String = "",
    val description: String? = null,
    val originalExtension: String = "mp4",
    val mimeType: String = "video/mp4",
    val durationMs: Long = 0L,
    val originalSizeBytes: Long = 0L,
    val sourceType: String = VideoSourceType.LOCAL_VAULT.code,
    val remoteStreamUrl: String? = null,
    val transcodeStatus: String = TranscodeStatus.QUEUED.code,
    val variants: Map<String, VideoVariant> = emptyMap(),
    val accessMode: String = AccessMode.PRIVATE.code,
    val allowedEmails: List<String> = emptyList(),
    val shareCode: String = "",
    val passwordProtected: Boolean = false,
    val passwordSalt: String? = null,
    val passwordHash: String? = null,
    val expiresAt: Timestamp? = null,
    val linkRevoked: Boolean = false,
    val allowDownload: Boolean = false,
    val viewCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedAccessMode: AccessMode
        get() = AccessMode.fromCode(accessMode)

    val parsedSourceType: VideoSourceType
        get() = VideoSourceType.fromCode(sourceType)

    val parsedTranscodeStatus: TranscodeStatus
        get() = TranscodeStatus.fromCode(transcodeStatus)

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        val exp = expiresAt ?: return false
        return exp.toDate().time <= nowMs
    }

    fun readyResolutions(): List<VideoResolution> =
        VideoResolution.entries.filter { res ->
            variants[res.label]?.parsedStatus == VariantStatus.READY
        }

    fun shareDeepLink(): String = "streamvault://watch/$shareCode"
    fun shareWebLink(): String = "https://streamvault.app/watch/$shareCode"
}

@Keep
@IgnoreExtraProperties
data class ShareLinkRecord(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val ownerId: String = "",
    val accessMode: String = AccessMode.PRIVATE.code,
    val linkRevoked: Boolean = false,
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AccessLogEntry(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val ownerId: String = "",
    val viewerUid: String = "",
    val viewerEmail: String = "",
    val action: String = "STREAM",
    val resolutionPlayed: String = "NONE",
    @ServerTimestamp val createdAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

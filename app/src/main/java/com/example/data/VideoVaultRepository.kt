package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class VideoVaultRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("กรุณาเข้าสู่ระบบด้วย Google ก่อนดำเนินการ")

    private fun requireUserEmail(): String =
        auth.currentUser?.email?.lowercase(Locale.ROOT)?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("ไม่พบอีเมลบัญชี Google ที่ยืนยันแล้ว")

    fun observeMyVideos(ownerId: String): Flow<List<VideoAsset>> = flow {
        require(ownerId.isNotBlank()) { "ownerId must not be blank" }
        val path = "videos"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerId", ownerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoAsset::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == ownerId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSharedWithMe(userEmail: String): Flow<List<VideoAsset>> = flow {
        val normalizedEmail = userEmail.lowercase(Locale.ROOT).trim()
        if (normalizedEmail.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val uid = auth.currentUser?.uid
        val path = "videos"
        emitAll(
            db.collection(path)
                .whereEqualTo("accessMode", AccessMode.RESTRICTED.code)
                .whereEqualTo("linkRevoked", false)
                .whereArrayContains("allowedEmails", normalizedEmail)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoAsset::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .filter { it.ownerId != uid && !it.isExpired() }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePublicVideos(): Flow<List<VideoAsset>> = flow {
        val path = "videos"
        emitAll(
            db.collection(path)
                .whereEqualTo("accessMode", AccessMode.PUBLIC.code)
                .whereEqualTo("linkRevoked", false)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoAsset::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .filter { !it.isExpired() }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAccessLogs(videoId: String, ownerId: String): Flow<List<AccessLogEntry>> = flow {
        require(videoId.isNotBlank() && ownerId.isNotBlank())
        val path = "videos/$videoId/accessLogs"
        emitAll(
            db.collection("videos")
                .document(videoId)
                .collection("accessLogs")
                .whereEqualTo("ownerId", ownerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AccessLogEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == ownerId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createVideoRecord(
        videoId: String,
        title: String,
        description: String?,
        originalExtension: String,
        mimeType: String,
        durationMs: Long,
        originalSizeBytes: Long,
        sourceType: VideoSourceType,
        remoteStreamUrl: String?,
        transcodeStatus: TranscodeStatus,
        initialVariants: Map<String, VideoVariant>,
        accessMode: AccessMode,
        allowedEmails: List<String>,
        shareCode: String,
        passwordProtected: Boolean,
        passwordSalt: String?,
        passwordHash: String?,
        expiresAt: Timestamp?,
        allowDownload: Boolean = false
    ): Result<String> {
        val docPath = "videos/$videoId"
        return try {
            val uid = requireUserId()
            val email = requireUserEmail()
            val displayName = (auth.currentUser?.displayName ?: email.substringBefore("@")).take(100)
            val safeTitle = title.trim().ifBlank { "วิดีโอไม่มีชื่อ" }.take(120)
            val safeExt = originalExtension.trim().lowercase(Locale.ROOT).ifBlank { "mp4" }.take(16)
            val safeMime = mimeType.trim().lowercase(Locale.ROOT)
            require(safeMime.startsWith("video/")) { "ระบบรองรับเฉพาะไฟล์วิดีโอเท่านั้น" }
            val cleanEmails = allowedEmails
                .map { it.lowercase(Locale.ROOT).trim() }
                .filter { it.isNotBlank() && it.contains("@") }
                .distinct()
                .take(20)

            val variantsMap = initialVariants.mapValues { (_, v) -> v.toMap() }

            val videoPayload = mutableMapOf<String, Any?>(
                "ownerId" to uid,
                "ownerEmail" to email,
                "ownerName" to displayName,
                "title" to safeTitle,
                "description" to description?.trim()?.take(500)?.takeIf { it.isNotBlank() },
                "originalExtension" to safeExt,
                "mimeType" to safeMime.take(80),
                "durationMs" to durationMs.coerceAtLeast(0L),
                "originalSizeBytes" to originalSizeBytes.coerceAtLeast(0L),
                "sourceType" to sourceType.code,
                "remoteStreamUrl" to remoteStreamUrl?.trim()?.take(1000)?.takeIf { it.isNotBlank() },
                "transcodeStatus" to transcodeStatus.code,
                "variants" to variantsMap,
                "accessMode" to accessMode.code,
                "allowedEmails" to cleanEmails,
                "shareCode" to shareCode,
                "passwordProtected" to passwordProtected,
                "passwordSalt" to passwordSalt?.takeIf { passwordProtected && it.isNotBlank() },
                "passwordHash" to passwordHash?.takeIf { passwordProtected && it.isNotBlank() },
                "expiresAt" to expiresAt,
                "linkRevoked" to false,
                "allowDownload" to allowDownload,
                "viewCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            db.collection("videos").document(videoId).set(videoPayload).await()

            val sharePayload = mutableMapOf<String, Any?>(
                "videoId" to videoId,
                "ownerId" to uid,
                "accessMode" to accessMode.code,
                "linkRevoked" to false,
                "expiresAt" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            db.collection("shareLinks").document(shareCode).set(sharePayload).await()
            Result.success(videoId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTranscodeProgress(
        videoId: String,
        transcodeStatus: TranscodeStatus,
        variants: Map<String, VideoVariant>
    ): Result<Unit> {
        val docPath = "videos/$videoId"
        return try {
            requireUserId()
            val variantsMap = variants.mapValues { (_, v) -> v.toMap() }
            db.collection("videos").document(videoId).update(
                mapOf(
                    "transcodeStatus" to transcodeStatus.code,
                    "variants" to variantsMap,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateAccessSettings(
        videoId: String,
        shareCode: String,
        title: String,
        accessMode: AccessMode,
        allowedEmails: List<String>,
        passwordProtected: Boolean,
        passwordSalt: String?,
        passwordHash: String?,
        expiresAt: Timestamp?,
        linkRevoked: Boolean,
        allowDownload: Boolean
    ): Result<Unit> {
        val docPath = "videos/$videoId"
        return try {
            requireUserId()
            val safeTitle = title.trim().ifBlank { "วิดีโอไม่มีชื่อ" }.take(120)
            val cleanEmails = allowedEmails
                .map { it.lowercase(Locale.ROOT).trim() }
                .filter { it.isNotBlank() && it.contains("@") }
                .distinct()
                .take(20)

            val videoUpdate = mutableMapOf<String, Any>(
                "title" to safeTitle,
                "accessMode" to accessMode.code,
                "allowedEmails" to cleanEmails,
                "passwordProtected" to passwordProtected,
                "linkRevoked" to linkRevoked,
                "allowDownload" to allowDownload,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (passwordProtected && !passwordSalt.isNullOrBlank() && !passwordHash.isNullOrBlank()) {
                videoUpdate["passwordSalt"] = passwordSalt
                videoUpdate["passwordHash"] = passwordHash
            } else if (!passwordProtected) {
                videoUpdate["passwordSalt"] = FieldValue.delete()
                videoUpdate["passwordHash"] = FieldValue.delete()
            }
            if (expiresAt != null) {
                videoUpdate["expiresAt"] = expiresAt
            } else {
                videoUpdate["expiresAt"] = FieldValue.delete()
            }

            db.collection("videos").document(videoId).update(videoUpdate).await()

            val linkUpdate = mutableMapOf<String, Any>(
                "accessMode" to accessMode.code,
                "linkRevoked" to linkRevoked,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (expiresAt != null) {
                linkUpdate["expiresAt"] = expiresAt
            } else {
                linkUpdate["expiresAt"] = FieldValue.delete()
            }
            db.collection("shareLinks").document(shareCode).update(linkUpdate).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun setLinkRevoked(
        videoId: String,
        shareCode: String,
        revoked: Boolean
    ): Result<Unit> {
        val docPath = "videos/$videoId"
        return try {
            requireUserId()
            db.collection("videos").document(videoId).update(
                mapOf(
                    "linkRevoked" to revoked,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("shareLinks").document(shareCode).update(
                mapOf(
                    "linkRevoked" to revoked,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun rotateShareCode(video: VideoAsset): Result<String> {
        val docPath = "videos/${video.id}"
        return try {
            val uid = requireUserId()
            val newCode = SecurityUtils.generateShareCode()
            val sharePayload = mutableMapOf<String, Any?>(
                "videoId" to video.id,
                "ownerId" to uid,
                "accessMode" to video.accessMode,
                "linkRevoked" to video.linkRevoked,
                "expiresAt" to video.expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            db.collection("shareLinks").document(newCode).set(sharePayload).await()
            db.collection("videos").document(video.id).update(
                mapOf(
                    "shareCode" to newCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (video.shareCode.isNotBlank() && video.shareCode != newCode) {
                try {
                    db.collection("shareLinks").document(video.shareCode).delete().await()
                } catch (_: Exception) {
                }
            }
            Result.success(newCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun resolveShareCode(rawInput: String): Result<VideoAsset> {
        val code = SecurityUtils.extractShareCode(rawInput)
        if (code.length < 6) {
            return Result.failure(IllegalArgumentException("รูปแบบรหัสหรือลิงก์แชร์ไม่ถูกต้อง"))
        }
        val linkPath = "shareLinks/$code"
        return try {
            val uid = requireUserId()
            val linkSnap = db.collection("shareLinks").document(code).get().await()
            if (!linkSnap.exists()) {
                return Result.failure(IllegalStateException("ไม่พบลิงก์แชร์นี้หรือวิดีโอถูกลบแล้ว"))
            }
            val linkRecord = linkSnap.toObject(
                ShareLinkRecord::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("ข้อมูลลิงก์แชร์ไม่สมบูรณ์"))

            val isOwner = linkRecord.ownerId == uid
            if (!isOwner) {
                if (linkRecord.linkRevoked || linkRecord.accessMode == AccessMode.PRIVATE.code) {
                    return Result.failure(SecurityException("ลิงก์นี้ถูกปิดใช้งานหรือตั้งเป็นส่วนตัวแล้ว"))
                }
                val exp = linkRecord.expiresAt
                if (exp != null && exp.toDate().time <= System.currentTimeMillis()) {
                    return Result.failure(SecurityException("ลิงก์แชร์นี้หมดอายุการใช้งานแล้ว"))
                }
            }

            val videoSnap = db.collection("videos").document(linkRecord.videoId).get().await()
            val video = videoSnap.toObject(
                VideoAsset::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(SecurityException("คุณไม่มีสิทธิ์เข้าถึงวิดีโอนี้"))

            if (!isOwner && video.isExpired()) {
                return Result.failure(SecurityException("ลิงก์แชร์นี้หมดอายุการใช้งานแล้ว"))
            }
            Result.success(video)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            handleFirestoreError(e, OperationType.GET, linkPath)
            val msg = if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                "บัญชีของคุณไม่มีสิทธิ์เข้าถึงวิดีโอนี้ หรือลิงก์หมดอายุ/ถูกยกเลิกแล้ว"
            } else {
                e.localizedMessage ?: "ไม่สามารถตรวจสอบลิงก์ได้"
            }
            Result.failure(SecurityException(msg, e))
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, linkPath)
            Result.failure(e)
        }
    }

    suspend fun recordStreamEvent(
        video: VideoAsset,
        action: String,
        resolutionPlayed: String,
        incrementView: Boolean = (action == "STREAM")
    ): Result<Unit> {
        val logPath = "videos/${video.id}/accessLogs"
        return try {
            val uid = requireUserId()
            val email = auth.currentUser?.email?.lowercase(Locale.ROOT)?.trim() ?: ""
            if (incrementView) {
                db.collection("videos").document(video.id).update(
                    mapOf(
                        "viewCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val logPayload = mapOf(
                "videoId" to video.id,
                "ownerId" to video.ownerId,
                "viewerUid" to uid,
                "viewerEmail" to email.take(120),
                "action" to action,
                "resolutionPlayed" to resolutionPlayed,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("videos")
                .document(video.id)
                .collection("accessLogs")
                .document()
                .set(logPayload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, logPath)
            Result.failure(e)
        }
    }

    suspend fun deleteVideo(videoId: String, shareCode: String): Result<Unit> {
        val docPath = "videos/$videoId"
        return try {
            requireUserId()
            if (shareCode.isNotBlank()) {
                try {
                    db.collection("shareLinks").document(shareCode).delete().await()
                } catch (_: Exception) {
                    // Continue deleting parent video even if link was absent
                }
            }
            db.collection("videos").document(videoId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}

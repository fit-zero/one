package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.VideoAiAssistant
import com.example.ai.VideoAiState
import com.example.data.AccessLogEntry
import com.example.data.AccessMode
import com.example.data.SecurityUtils
import com.example.data.TranscodeStatus
import com.example.data.UiState
import com.example.data.ValidatedVideoFile
import com.example.data.VariantStatus
import com.example.data.VideoAsset
import com.example.data.VideoResolution
import com.example.data.VideoSourceType
import com.example.data.VideoValidationResult
import com.example.data.VideoVariant
import com.example.data.VideoVaultRepository
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.media.TranscodeVideoWorker
import com.example.media.VideoTranscoder
import com.example.media.VideoVaultStorage
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.Date
import java.util.UUID

data class PendingLocalUpload(
    val uri: Uri,
    val validated: ValidatedVideoFile
)

data class ActiveTranscodeJob(
    val videoId: String,
    val title: String,
    val currentResolution: String,
    val percent: Int,
    val completedCount: Int,
    val totalCount: Int
)

sealed interface ShareResolutionGate {
    data object Idle : ShareResolutionGate
    data object Loading : ShareResolutionGate
    data class PasswordRequired(val video: VideoAsset, val error: String? = null) : ShareResolutionGate
    data class Denied(val reason: String) : ShareResolutionGate
}

class VaultViewModel(
    private val appContext: Context,
    private val repository: VideoVaultRepository,
    private val vaultStorage: VideoVaultStorage,
    private val transcoder: VideoTranscoder,
    val currentUserId: String,
    val currentUserEmail: String,
    private val aiAssistant: VideoAiAssistant = VideoAiAssistant()
) : ViewModel() {

    val myVideosState: StateFlow<UiState<List<VideoAsset>>> =
        repository.observeMyVideos(currentUserId)
            .map<List<VideoAsset>, UiState<List<VideoAsset>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                emit(UiState.Error(root.localizedMessage ?: "ไม่สามารถโหลดคลังวิดีโอได้"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val sharedWithMeState: StateFlow<UiState<List<VideoAsset>>> =
        repository.observeSharedWithMe(currentUserEmail)
            .map<List<VideoAsset>, UiState<List<VideoAsset>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                emit(UiState.Error(root.localizedMessage ?: "ไม่สามารถโหลดวิดีโอที่แชร์ถึงคุณได้"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val publicVideosState: StateFlow<UiState<List<VideoAsset>>> =
        repository.observePublicVideos()
            .map<List<VideoAsset>, UiState<List<VideoAsset>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                emit(UiState.Error(root.localizedMessage ?: "ไม่สามารถโหลดวิดีโอสาธารณะได้"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    private val _selectedVideoForLogs = MutableStateFlow<String?>(null)
    val selectedVideoLogs: StateFlow<List<AccessLogEntry>> =
        _selectedVideoForLogs
            .flatMapLatest { videoId ->
                if (videoId.isNullOrBlank()) {
                    flowOf(emptyList())
                } else {
                    repository.observeAccessLogs(videoId, currentUserId)
                        .catch { error ->
                            if (error is CancellationException) throw error
                            emit(emptyList())
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    private val _shareGate = MutableStateFlow<ShareResolutionGate>(ShareResolutionGate.Idle)
    val shareGate: StateFlow<ShareResolutionGate> = _shareGate.asStateFlow()

    private val _activePlayerVideo = MutableStateFlow<VideoAsset?>(null)
    val activePlayerVideo: StateFlow<VideoAsset?> = _activePlayerVideo.asStateFlow()

    private val _vaultBytes = MutableStateFlow(0L)
    val vaultBytes: StateFlow<Long> = _vaultBytes.asStateFlow()

    val activeTranscodeJobs: StateFlow<List<ActiveTranscodeJob>> =
        WorkManager.getInstance(appContext)
            .getWorkInfosByTagFlow(TranscodeVideoWorker.TAG_TRANSCODE_PIPELINE)
            .map { infos ->
                infos.filter {
                    it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
                }.mapNotNull { info ->
                    val videoId = info.progress.getString(TranscodeVideoWorker.PROGRESS_VIDEO_ID)
                        ?: return@mapNotNull null
                    ActiveTranscodeJob(
                        videoId = videoId,
                        title = info.progress.getString(TranscodeVideoWorker.PROGRESS_TITLE) ?: "วิดีโอ",
                        currentResolution = info.progress.getString(TranscodeVideoWorker.PROGRESS_RESOLUTION) ?: "360p",
                        percent = info.progress.getInt(TranscodeVideoWorker.PROGRESS_PERCENT, 0),
                        completedCount = info.progress.getInt(TranscodeVideoWorker.PROGRESS_COMPLETED_COUNT, 0),
                        totalCount = info.progress.getInt(TranscodeVideoWorker.PROGRESS_TOTAL_COUNT, 4)
                    )
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(emptyList())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    private val _videoAiState = MutableStateFlow<VideoAiState>(VideoAiState.Idle)
    val videoAiState: StateFlow<VideoAiState> = _videoAiState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    init {
        refreshVaultStorageSize()
    }

    fun refreshVaultStorageSize() {
        viewModelScope.launch {
            _vaultBytes.value = vaultStorage.totalVaultBytes()
        }
    }

    fun validatePickedVideo(context: Context, uri: Uri): VideoValidationResult =
        SecurityUtils.validateVideoOnly(context, uri)

    /**
     * Uploads video metadata immediately and enqueues background WorkManager transcoding (360p-1080p).
     */
    fun uploadLocalVideo(
        upload: PendingLocalUpload,
        title: String,
        description: String?,
        accessMode: AccessMode,
        allowedEmails: List<String>,
        password: String?,
        expiryMillis: Long?,
        allowDownload: Boolean
    ) {
        val videoId = "vid_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val shareCode = SecurityUtils.generateShareCode()
        val hasPassword = !password.isNullOrBlank()
        val salt = if (hasPassword) SecurityUtils.generateSalt() else null
        val hash = if (hasPassword && salt != null) SecurityUtils.hashPassword(password, salt) else null
        val expiresAt = expiryMillis?.let { Timestamp(Date(it)) }

        viewModelScope.launch {
            try {
                val inspection = vaultStorage.importAndInspect(
                    sourceUri = upload.uri,
                    videoId = videoId,
                    extension = upload.validated.extension
                )

                val initialVariants = VideoResolution.entries.associate { res ->
                    val w = if (inspection.width > 0 && inspection.height > 0) {
                        ((inspection.width.toDouble() / inspection.height.toDouble()) * res.targetHeight).toLong()
                    } else {
                        ((res.targetHeight * 16) / 9).toLong()
                    }
                    res.label to VideoVariant(
                        status = VariantStatus.PENDING.code,
                        width = w,
                        height = res.targetHeight.toLong(),
                        sizeBytes = 0L,
                        bitrateKbps = res.targetBitrateKbps.toLong(),
                        localPath = inspection.sourceFile.absolutePath
                    )
                }

                val createRes = repository.createVideoRecord(
                    videoId = videoId,
                    title = title,
                    description = description,
                    originalExtension = upload.validated.extension,
                    mimeType = upload.validated.mimeType,
                    durationMs = inspection.durationMs,
                    originalSizeBytes = inspection.sizeBytes.coerceAtLeast(upload.validated.sizeBytes),
                    sourceType = VideoSourceType.LOCAL_VAULT,
                    remoteStreamUrl = null,
                    transcodeStatus = TranscodeStatus.QUEUED,
                    initialVariants = initialVariants,
                    accessMode = accessMode,
                    allowedEmails = allowedEmails,
                    shareCode = shareCode,
                    passwordProtected = hasPassword,
                    passwordSalt = salt,
                    passwordHash = hash,
                    expiresAt = expiresAt,
                    allowDownload = allowDownload
                )

                if (createRes.isFailure) {
                    vaultStorage.deleteVideoFiles(videoId)
                    _snackbarEvents.emit(
                        createRes.exceptionOrNull()?.localizedMessage ?: "บันทึกข้อมูลวิดีโอขึ้น Cloud ไม่สำเร็จ"
                    )
                    return@launch
                }

                TranscodeVideoWorker.enqueue(
                    context = appContext,
                    videoId = videoId,
                    title = title,
                    sourcePath = inspection.sourceFile.absolutePath,
                    sourceWidth = inspection.width.coerceAtLeast(640),
                    sourceHeight = inspection.height.coerceAtLeast(360)
                )

                refreshVaultStorageSize()
                _snackbarEvents.emit("อัปโหลดวิดีโอแล้ว ระบบกำลังแปลงความละเอียด 360p–1080p เบื้องหลัง")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.emit(e.localizedMessage ?: "เกิดข้อผิดพลาดระหว่างนำเข้าวิดีโอ")
            }
        }
    }

    fun addRemoteVideoLink(
        title: String,
        streamUrl: String,
        description: String?,
        accessMode: AccessMode,
        allowedEmails: List<String>,
        password: String?,
        expiryMillis: Long?,
        allowDownload: Boolean
    ) {
        val cleanUrl = streamUrl.trim()
        if (!cleanUrl.startsWith("https://")) {
            viewModelScope.launch {
                _snackbarEvents.emit("กรุณากรอก URL สตรีมมิ่งที่ขึ้นต้นด้วย https://")
            }
            return
        }
        val videoId = "vid_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val shareCode = SecurityUtils.generateShareCode()
        val hasPassword = !password.isNullOrBlank()
        val salt = if (hasPassword) SecurityUtils.generateSalt() else null
        val hash = if (hasPassword && salt != null) SecurityUtils.hashPassword(password, salt) else null
        val expiresAt = expiryMillis?.let { Timestamp(Date(it)) }
        val ext = cleanUrl.substringBefore("?").substringAfterLast(".", "mp4")
            .lowercase().take(12).ifBlank { "mp4" }

        val variants = VideoResolution.entries.associate { res ->
            res.label to VideoVariant(
                status = VariantStatus.READY.code,
                width = ((res.targetHeight * 16) / 9).toLong(),
                height = res.targetHeight.toLong(),
                sizeBytes = 0L,
                bitrateKbps = res.targetBitrateKbps.toLong(),
                streamUrl = cleanUrl
            )
        }

        viewModelScope.launch {
            val result = repository.createVideoRecord(
                videoId = videoId,
                title = title,
                description = description,
                originalExtension = ext,
                mimeType = "video/mp4",
                durationMs = 0L,
                originalSizeBytes = 0L,
                sourceType = VideoSourceType.REMOTE_STREAM,
                remoteStreamUrl = cleanUrl,
                transcodeStatus = TranscodeStatus.COMPLETED,
                initialVariants = variants,
                accessMode = accessMode,
                allowedEmails = allowedEmails,
                shareCode = shareCode,
                passwordProtected = hasPassword,
                passwordSalt = salt,
                passwordHash = hash,
                expiresAt = expiresAt,
                allowDownload = allowDownload
            )
            if (result.isSuccess) {
                _snackbarEvents.emit("เพิ่มลิงก์สตรีมมิ่งเข้าคลาวด์สำเร็จ")
            } else {
                _snackbarEvents.emit(result.exceptionOrNull()?.localizedMessage ?: "บันทึกข้อมูลไม่สำเร็จ")
            }
        }
    }

    /**
     * Viewer-initiated on-demand transcoding for a chosen resolution (360p-1080p) on a local video.
     */
    suspend fun prepareViewerChosenResolution(
        video: VideoAsset,
        resolution: VideoResolution,
        onPercent: (Int) -> Unit
    ): Uri? {
        if (video.parsedSourceType == VideoSourceType.REMOTE_STREAM) {
            return video.remoteStreamUrl?.let { Uri.parse(it) }
        }
        val renderedFile = vaultStorage.variantOutputFile(video.id, resolution.label)
        if (renderedFile.exists() && renderedFile.length() > 0L) {
            return Uri.fromFile(renderedFile)
        }
        val dir = vaultStorage.videoDir(video.id)
        val sourceFile = dir.listFiles()?.firstOrNull { it.name.startsWith("source.") }
            ?: return resolvePlayableUri(video, resolution)

        val variants = transcoder.transcodeAll(
            videoId = video.id,
            title = video.title,
            sourceFile = sourceFile,
            sourceWidth = 1280,
            sourceHeight = 720,
            targetResolutions = listOf(resolution),
            onProgress = { progress -> onPercent(progress.currentPercent) }
        )
        val produced = variants[resolution.label]
        if (produced?.parsedStatus == VariantStatus.READY && !produced.localPath.isNullOrBlank()) {
            if (video.ownerId == currentUserId) {
                val merged = video.variants.toMutableMap().apply { put(resolution.label, produced) }
                repository.updateTranscodeProgress(video.id, TranscodeStatus.COMPLETED, merged)
            }
            refreshVaultStorageSize()
            return Uri.fromFile(File(produced.localPath))
        }
        return Uri.fromFile(sourceFile)
    }

    fun updateAccessSettings(
        video: VideoAsset,
        title: String,
        accessMode: AccessMode,
        allowedEmails: List<String>,
        passwordEnabled: Boolean,
        newPassword: String?,
        newExpiryMillis: Long?,
        clearExpiry: Boolean,
        linkRevoked: Boolean,
        allowDownload: Boolean,
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val shouldUpdateHash = passwordEnabled && !newPassword.isNullOrBlank()
            val salt = if (shouldUpdateHash) SecurityUtils.generateSalt() else video.passwordSalt
            val hash = if (shouldUpdateHash && salt != null) SecurityUtils.hashPassword(newPassword, salt) else video.passwordHash
            val effectiveProtected = passwordEnabled && !salt.isNullOrBlank() && !hash.isNullOrBlank()

            val expiresAt = when {
                clearExpiry -> null
                newExpiryMillis != null -> Timestamp(Date(newExpiryMillis))
                else -> video.expiresAt
            }

            val result = repository.updateAccessSettings(
                videoId = video.id,
                shareCode = video.shareCode,
                title = title,
                accessMode = accessMode,
                allowedEmails = allowedEmails,
                passwordProtected = effectiveProtected,
                passwordSalt = salt,
                passwordHash = hash,
                expiresAt = expiresAt,
                linkRevoked = linkRevoked,
                allowDownload = allowDownload
            )
            if (result.isSuccess) {
                _snackbarEvents.emit("บันทึกการตั้งค่าสิทธิ์และลิงก์แชร์แล้ว")
                onComplete(true)
            } else {
                _snackbarEvents.emit(result.exceptionOrNull()?.localizedMessage ?: "อัปเดตสิทธิ์ไม่สำเร็จ")
                onComplete(false)
            }
        }
    }

    fun toggleLinkRevoked(video: VideoAsset) {
        viewModelScope.launch {
            val nextRevoked = !video.linkRevoked
            val res = repository.setLinkRevoked(video.id, video.shareCode, nextRevoked)
            if (res.isSuccess) {
                _snackbarEvents.emit(
                    if (nextRevoked) "ระงับลิงก์แชร์ชั่วคราวแล้ว" else "เปิดใช้งานลิงก์แชร์อีกครั้งแล้ว"
                )
            } else {
                _snackbarEvents.emit("ไม่สามารถเปลี่ยนสถานะลิงก์ได้")
            }
        }
    }

    fun rotateShareLink(video: VideoAsset) {
        viewModelScope.launch {
            val res = repository.rotateShareCode(video)
            if (res.isSuccess) {
                _snackbarEvents.emit("สร้างรหัสลิงก์แชร์ใหม่แล้ว ลิงก์เดิมถูกยกเลิกทันที")
            } else {
                _snackbarEvents.emit(res.exceptionOrNull()?.localizedMessage ?: "ไม่สามารถเปลี่ยนลิงก์แชร์ได้")
            }
        }
    }

    fun requeueTranscode(video: VideoAsset) {
        val dir = vaultStorage.videoDir(video.id)
        val sourceFile = dir.listFiles()?.firstOrNull { it.name.startsWith("source.") }
        if (sourceFile == null || !sourceFile.exists()) {
            notifyMessage("ไม่พบไฟล์ต้นฉบับสำหรับการแปลงไฟล์ใหม่")
            return
        }
        TranscodeVideoWorker.enqueue(
            context = appContext,
            videoId = video.id,
            title = video.title,
            sourcePath = sourceFile.absolutePath,
            sourceWidth = 1280,
            sourceHeight = 720
        )
        notifyMessage("ส่งเข้าคิวประมวลผลความละเอียด 360p–1080p ใหม่แล้ว")
    }

    fun cancelTranscode(videoId: String) {
        TranscodeVideoWorker.cancel(appContext, videoId)
        notifyMessage("ยกเลิกงานแปลงวิดีโอเบื้องหลังแล้ว")
    }

    fun deleteVideo(video: VideoAsset) {
        viewModelScope.launch {
            TranscodeVideoWorker.cancel(appContext, video.id)
            val res = repository.deleteVideo(video.id, video.shareCode)
            if (res.isSuccess) {
                vaultStorage.deleteVideoFiles(video.id)
                refreshVaultStorageSize()
                _snackbarEvents.emit("ลบวิดีโอออกจากคลาวด์แล้ว")
            } else {
                _snackbarEvents.emit(res.exceptionOrNull()?.localizedMessage ?: "ลบวิดีโอไม่สำเร็จ")
            }
        }
    }

    fun observeLogsForVideo(videoId: String?) {
        _selectedVideoForLogs.value = videoId
    }

    fun recordResolutionSwitch(video: VideoAsset, resolutionLabel: String) {
        viewModelScope.launch {
            repository.recordStreamEvent(
                video = video,
                action = "STREAM",
                resolutionPlayed = resolutionLabel,
                incrementView = false
            )
        }
    }

    fun openVideoForPlayback(video: VideoAsset) {
        if (video.ownerId != currentUserId) {
            if (video.linkRevoked) {
                _shareGate.value = ShareResolutionGate.Denied("เจ้าของได้เพิกถอนสิทธิ์การเข้าถึงวิดีโอนี้แล้ว")
                return
            }
            if (video.isExpired()) {
                _shareGate.value = ShareResolutionGate.Denied("ลิงก์เข้าถึงวิดีโอนี้หมดอายุแล้ว")
                return
            }
            if (video.passwordProtected) {
                _shareGate.value = ShareResolutionGate.PasswordRequired(video)
                return
            }
        }
        launchPlayer(video, initialResolution = "AUTO_ABR")
    }

    fun resolveShareInput(rawInput: String) {
        viewModelScope.launch {
            _shareGate.value = ShareResolutionGate.Loading
            val res = repository.resolveShareCode(rawInput)
            if (res.isFailure) {
                _shareGate.value = ShareResolutionGate.Denied(
                    res.exceptionOrNull()?.localizedMessage ?: "ไม่สามารถเข้าถึงลิงก์นี้ได้"
                )
                return@launch
            }
            val video = res.getOrThrow()
            repository.recordStreamEvent(video, action = "LINK_OPEN", resolutionPlayed = "NONE")

            if (video.ownerId != currentUserId && video.passwordProtected) {
                _shareGate.value = ShareResolutionGate.PasswordRequired(video)
            } else {
                _shareGate.value = ShareResolutionGate.Idle
                launchPlayer(video, initialResolution = "AUTO_ABR")
            }
        }
    }

    fun submitSharePassword(video: VideoAsset, enteredPassword: String) {
        val salt = video.passwordSalt.orEmpty()
        val hash = video.passwordHash.orEmpty()
        if (SecurityUtils.verifyPassword(enteredPassword, salt, hash)) {
            _shareGate.value = ShareResolutionGate.Idle
            launchPlayer(video, initialResolution = "AUTO_ABR")
        } else {
            viewModelScope.launch {
                repository.recordStreamEvent(video, action = "PASSWORD_FAILED", resolutionPlayed = "NONE")
            }
            _shareGate.value = ShareResolutionGate.PasswordRequired(
                video = video,
                error = "รหัสผ่านไม่ถูกต้อง กรุณาลองใหม่อีกครั้ง"
            )
        }
    }

    fun dismissShareGate() {
        _shareGate.value = ShareResolutionGate.Idle
    }

    private fun launchPlayer(video: VideoAsset, initialResolution: String) {
        _activePlayerVideo.value = video
        viewModelScope.launch {
            repository.recordStreamEvent(video, action = "STREAM", resolutionPlayed = initialResolution)
        }
    }

    fun closePlayer() {
        _activePlayerVideo.value = null
    }

    fun resolveThumbnailFile(videoId: String): File? {
        val file = vaultStorage.thumbnailFile(videoId)
        return if (file.exists() && file.length() > 0L) file else null
    }

    fun resolvePlayableUri(video: VideoAsset, resolution: VideoResolution): Uri? {
        val rendered = vaultStorage.variantOutputFile(video.id, resolution.label)
        if (rendered.exists() && rendered.length() > 0L) {
            return Uri.fromFile(rendered)
        }
        val variant = video.variants[resolution.label]
        val localPath = variant?.localPath
        if (!localPath.isNullOrBlank()) {
            val f = File(localPath)
            if (f.exists() && f.length() > 0L) return Uri.fromFile(f)
        }
        val streamUrl = variant?.streamUrl ?: video.remoteStreamUrl
        if (!streamUrl.isNullOrBlank()) {
            return Uri.parse(streamUrl)
        }
        val dir = vaultStorage.videoDir(video.id)
        val sourceCandidate = dir.listFiles()?.firstOrNull { it.name.startsWith("source.") }
        return sourceCandidate?.let { Uri.fromFile(it) }
    }

    fun downloadVideo(video: VideoAsset, resolution: VideoResolution = VideoResolution.P720) {
        if (video.ownerId != currentUserId && !video.allowDownload) {
            notifyMessage("เจ้าของตั้งค่าสิทธิ์ให้ดูได้อย่างเดียว ไม่อนุญาตให้ดาวน์โหลด")
            return
        }
        viewModelScope.launch {
            val renderedFile = vaultStorage.variantOutputFile(video.id, resolution.label)
                .takeIf { it.exists() && it.length() > 0L }
            val sourceFile = vaultStorage.videoDir(video.id).listFiles()
                ?.firstOrNull { it.name.startsWith("source.") }
            val localCandidate = renderedFile ?: sourceFile

            val saveRes = vaultStorage.saveVideoToDownloads(
                title = video.title,
                extension = if (renderedFile != null) "mp4" else video.originalExtension,
                mimeType = if (renderedFile != null) "video/mp4" else video.mimeType,
                localFile = localCandidate,
                remoteUrl = video.remoteStreamUrl
            )
            if (saveRes.isSuccess) {
                repository.recordStreamEvent(
                    video = video,
                    action = "DOWNLOAD",
                    resolutionPlayed = resolution.label,
                    incrementView = false
                )
                _snackbarEvents.emit(saveRes.getOrThrow())
            } else {
                _snackbarEvents.emit(
                    saveRes.exceptionOrNull()?.localizedMessage ?: "ดาวน์โหลดวิดีโอไม่สำเร็จ"
                )
            }
        }
    }

    fun generateAiShareBriefing(
        title: String,
        extension: String,
        accessMode: AccessMode,
        passwordProtected: Boolean,
        hasExpiration: Boolean,
        allowDownload: Boolean,
        shareLink: String?,
        videoIdForThumb: String? = null
    ) {
        viewModelScope.launch {
            _videoAiState.value = VideoAiState.Loading
            try {
                val thumbFile = videoIdForThumb?.let { resolveThumbnailFile(it) }
                val briefing = aiAssistant.generateShareBriefing(
                    title = title,
                    extension = extension,
                    accessModeTh = accessMode.titleTh,
                    passwordProtected = passwordProtected,
                    hasExpiration = hasExpiration,
                    allowDownload = allowDownload,
                    shareLink = shareLink,
                    thumbnailFile = thumbFile
                )
                _videoAiState.value = VideoAiState.Success(briefing)
            } catch (e: TimeoutCancellationException) {
                Log.e("VaultViewModel", "Gemini AI briefing timed out", e)
                _videoAiState.value = VideoAiState.Error(
                    "การวิเคราะห์ด้วย AI ใช้เวลานานเกินกำหนด กรุณาลองใหม่อีกครั้ง"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("VaultViewModel", "Gemini AI briefing failed", e)
                _videoAiState.value = VideoAiState.Error(
                    e.localizedMessage ?: "ไม่สามารถเชื่อมต่อ Gemini AI ได้"
                )
            }
        }
    }

    fun resetAiState() {
        _videoAiState.value = VideoAiState.Idle
    }

    fun notifyMessage(msg: String) {
        viewModelScope.launch {
            _snackbarEvents.emit(msg)
        }
    }
}

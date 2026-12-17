package com.example.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.TranscodeStatus
import com.example.data.VariantStatus
import com.example.data.VideoResolution
import com.example.data.VideoVariant
import com.example.data.VideoVaultRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import java.io.File

class TranscodeVideoWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun doWork(): Result {
        val videoId = inputData.getString(KEY_VIDEO_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()
        val title = inputData.getString(KEY_TITLE)?.ifBlank { "วิดีโอ" } ?: "วิดีโอ"
        val sourcePath = inputData.getString(KEY_SOURCE_PATH)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()
        val sourceWidth = inputData.getInt(KEY_SOURCE_WIDTH, 1280)
        val sourceHeight = inputData.getInt(KEY_SOURCE_HEIGHT, 720)

        val sourceFile = File(sourcePath)
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return Result.failure()
        }

        if (Firebase.auth.currentUser == null) {
            return Result.failure()
        }

        val vaultStorage = VideoVaultStorage(applicationContext)
        val repository = VideoVaultRepository(applicationContext)
        val transcoder = VideoTranscoder(applicationContext, vaultStorage)

        val targetResolutions = listOf(
            VideoResolution.P360,
            VideoResolution.P480,
            VideoResolution.P720,
            VideoResolution.P1080
        )

        val initialVariants = targetResolutions.associate { res ->
            res.label to VideoVariant(
                status = VariantStatus.PENDING.code,
                width = ((res.targetHeight * 16) / 9).toLong(),
                height = res.targetHeight.toLong(),
                sizeBytes = 0L,
                bitrateKbps = res.targetBitrateKbps.toLong()
            )
        }

        try {
            try {
                setForeground(
                    createForegroundInfo(
                        videoId = videoId,
                        title = title,
                        progressText = "กำลังเตรียมประมวลผล 360p–1080p",
                        percent = 0
                    )
                )
            } catch (_: Exception) {
                // Non-fatal if background FGS/notification is suppressed
            }

            repository.updateTranscodeProgress(
                videoId = videoId,
                transcodeStatus = TranscodeStatus.PROCESSING,
                variants = initialVariants
            )

            var lastSyncedPercent = -1
            var lastSyncedResolution = ""

            val finalVariants = transcoder.transcodeAll(
                videoId = videoId,
                title = title,
                sourceFile = sourceFile,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
                targetResolutions = targetResolutions,
                onProgress = { update ->
                    val overallPercent = (
                        ((update.completedCount * 100) + update.currentPercent) /
                            update.totalCount.coerceAtLeast(1)
                        ).coerceIn(0, 100)

                    setProgress(
                        workDataOf(
                            PROGRESS_VIDEO_ID to videoId,
                            PROGRESS_TITLE to title,
                            PROGRESS_RESOLUTION to update.currentResolution.label,
                            PROGRESS_PERCENT to overallPercent,
                            PROGRESS_COMPLETED_COUNT to update.completedCount,
                            PROGRESS_TOTAL_COUNT to update.totalCount
                        )
                    )

                    val stepChanged = lastSyncedResolution != update.currentResolution.label
                    val milestoneReached = update.currentPercent == 0 ||
                        update.currentPercent == 100 ||
                        (update.currentPercent - lastSyncedPercent >= 25)

                    if (stepChanged || milestoneReached) {
                        lastSyncedResolution = update.currentResolution.label
                        lastSyncedPercent = update.currentPercent

                        try {
                            setForeground(
                                createForegroundInfo(
                                    videoId = videoId,
                                    title = title,
                                    progressText = "กำลังแปลง ${update.currentResolution.label} (${update.completedCount}/${update.totalCount}) • $overallPercent%",
                                    percent = overallPercent
                                )
                            )
                        } catch (_: Exception) {
                        }

                        if (update.currentPercent == 0 || update.currentPercent == 100) {
                            repository.updateTranscodeProgress(
                                videoId = videoId,
                                transcodeStatus = TranscodeStatus.PROCESSING,
                                variants = update.variantsSnapshot
                            )
                        }
                    }
                }
            )

            val readyCount = finalVariants.values.count { it.parsedStatus == VariantStatus.READY }
            val finalStatus = if (readyCount == targetResolutions.size) {
                TranscodeStatus.COMPLETED
            } else {
                TranscodeStatus.PARTIAL
            }

            repository.updateTranscodeProgress(
                videoId = videoId,
                transcodeStatus = finalStatus,
                variants = finalVariants
            )

            return Result.success(
                workDataOf(
                    PROGRESS_VIDEO_ID to videoId,
                    PROGRESS_PERCENT to 100
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    private fun createForegroundInfo(
        videoId: String,
        title: String,
        progressText: String,
        percent: Int
    ): ForegroundInfo {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val existing = notificationManager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "ประมวลผลวิดีโอเบื้องหลัง",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "แสดงความคืบหน้าการแปลงความละเอียดวิดีโอ 360p–1080p"
                }
                notificationManager.createNotificationChannel(channel)
            }
        }

        val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("StreamVault • $title")
            .setTicker("กำลังประมวลผลวิดีโอ")
            .setContentText(progressText)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent.coerceIn(0, 100), percent == 0)
            .addAction(android.R.drawable.ic_delete, "ยกเลิก", cancelIntent)
            .build()

        val notificationId = (videoId.hashCode() and 0x7FFFFFFF).coerceAtLeast(1001)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    companion object {
        const val TAG_TRANSCODE_PIPELINE = "transcode_pipeline"
        private const val CHANNEL_ID = "streamvault_transcode_channel"

        const val KEY_VIDEO_ID = "video_id"
        const val KEY_TITLE = "title"
        const val KEY_SOURCE_PATH = "source_path"
        const val KEY_SOURCE_WIDTH = "source_width"
        const val KEY_SOURCE_HEIGHT = "source_height"

        const val PROGRESS_VIDEO_ID = "progress_video_id"
        const val PROGRESS_TITLE = "progress_title"
        const val PROGRESS_RESOLUTION = "progress_resolution"
        const val PROGRESS_PERCENT = "progress_percent"
        const val PROGRESS_COMPLETED_COUNT = "progress_completed_count"
        const val PROGRESS_TOTAL_COUNT = "progress_total_count"

        fun uniqueWorkName(videoId: String): String = "transcode_$videoId"

        fun enqueue(
            context: Context,
            videoId: String,
            title: String,
            sourcePath: String,
            sourceWidth: Int,
            sourceHeight: Int
        ) {
            val request = OneTimeWorkRequestBuilder<TranscodeVideoWorker>()
                .addTag(TAG_TRANSCODE_PIPELINE)
                .setInputData(
                    workDataOf(
                        KEY_VIDEO_ID to videoId,
                        KEY_TITLE to title,
                        KEY_SOURCE_PATH to sourcePath,
                        KEY_SOURCE_WIDTH to sourceWidth,
                        KEY_SOURCE_HEIGHT to sourceHeight
                    )
                )
                .build()

            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(
                    uniqueWorkName(videoId),
                    ExistingWorkPolicy.REPLACE,
                    request
                )
        }

        fun cancel(context: Context, videoId: String) {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(uniqueWorkName(videoId))
        }
    }
}

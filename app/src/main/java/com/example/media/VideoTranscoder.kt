package com.example.media

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.data.VariantStatus
import com.example.data.VideoResolution
import com.example.data.VideoVariant
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

data class TranscodeProgressUpdate(
    val videoId: String,
    val title: String,
    val currentResolution: VideoResolution,
    val currentPercent: Int,
    val completedCount: Int,
    val totalCount: Int,
    val variantsSnapshot: Map<String, VideoVariant>
)

@OptIn(UnstableApi::class)
class VideoTranscoder(
    private val context: Context,
    private val vaultStorage: VideoVaultStorage
) {

    suspend fun transcodeAll(
        videoId: String,
        title: String,
        sourceFile: File,
        sourceWidth: Int,
        sourceHeight: Int,
        targetResolutions: List<VideoResolution>,
        onProgress: suspend (TranscodeProgressUpdate) -> Unit
    ): Map<String, VideoVariant> {
        val mainHandler = Handler(Looper.getMainLooper())
        val mutableVariants = targetResolutions.associate { res ->
            res.label to VideoVariant(
                status = VariantStatus.PENDING.code,
                width = estimateWidth(sourceWidth, sourceHeight, res.targetHeight).toLong(),
                height = res.targetHeight.toLong(),
                sizeBytes = 0L,
                bitrateKbps = res.targetBitrateKbps.toLong()
            )
        }.toMutableMap()

        val sortedTargets = targetResolutions.sortedBy { it.targetHeight }
        var completed = 0

        for (resolution in sortedTargets) {
            mutableVariants[resolution.label] = mutableVariants.getValue(resolution.label).copy(
                status = VariantStatus.PROCESSING.code
            )
            onProgress(
                TranscodeProgressUpdate(
                    videoId = videoId,
                    title = title,
                    currentResolution = resolution,
                    currentPercent = 0,
                    completedCount = completed,
                    totalCount = sortedTargets.size,
                    variantsSnapshot = mutableVariants.toMap()
                )
            )

            val outputFile = vaultStorage.variantOutputFile(videoId, resolution.label)
            if (outputFile.exists()) outputFile.delete()

            val resultVariant = transcodeSingleVariant(
                sourceFile = sourceFile,
                outputFile = outputFile,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
                resolution = resolution,
                mainHandler = mainHandler,
                onPercent = { percent ->
                    onProgress(
                        TranscodeProgressUpdate(
                            videoId = videoId,
                            title = title,
                            currentResolution = resolution,
                            currentPercent = percent,
                            completedCount = completed,
                            totalCount = sortedTargets.size,
                            variantsSnapshot = mutableVariants.toMap()
                        )
                    )
                }
            )

            mutableVariants[resolution.label] = resultVariant
            completed++

            onProgress(
                TranscodeProgressUpdate(
                    videoId = videoId,
                    title = title,
                    currentResolution = resolution,
                    currentPercent = 100,
                    completedCount = completed,
                    totalCount = sortedTargets.size,
                    variantsSnapshot = mutableVariants.toMap()
                )
            )
        }

        return mutableVariants.toMap()
    }

    private suspend fun transcodeSingleVariant(
        sourceFile: File,
        outputFile: File,
        sourceWidth: Int,
        sourceHeight: Int,
        resolution: VideoResolution,
        mainHandler: Handler,
        onPercent: suspend (Int) -> Unit
    ): VideoVariant = coroutineScope {
        val progressFlow = MutableStateFlow(0)
        val collectorJob = launch {
            progressFlow.collect { pct ->
                if (pct > 0) onPercent(pct)
            }
        }
        val result = try {
            withContext(Dispatchers.Main) {
                runMedia3Transformer(
                    sourceUri = Uri.fromFile(sourceFile),
                    outputPath = outputFile.absolutePath,
                    targetHeight = resolution.targetHeight,
                    mainHandler = mainHandler,
                    onPercent = { pct -> progressFlow.value = pct }
                )
            }
        } finally {
            collectorJob.cancel()
        }

        when (result) {
            is SingleExportOutcome.Success -> {
                onPercent(100)
                val outSize = outputFile.length().coerceAtLeast(result.exportResult.fileSizeBytes.coerceAtLeast(0L))
                val outW = if (result.exportResult.width > 0) result.exportResult.width else estimateWidth(sourceWidth, sourceHeight, resolution.targetHeight)
                val outH = if (result.exportResult.height > 0) result.exportResult.height else resolution.targetHeight
                val bitrate = if (result.exportResult.averageVideoBitrate > 0) {
                    (result.exportResult.averageVideoBitrate / 1000L).coerceAtLeast(100L)
                } else {
                    resolution.targetBitrateKbps.toLong()
                }
                VideoVariant(
                    status = VariantStatus.READY.code,
                    width = outW.toLong(),
                    height = outH.toLong(),
                    sizeBytes = outSize,
                    bitrateKbps = bitrate,
                    localPath = outputFile.absolutePath
                )
            }

            is SingleExportOutcome.Failure -> {
                VideoVariant(
                    status = VariantStatus.FAILED.code,
                    width = estimateWidth(sourceWidth, sourceHeight, resolution.targetHeight).toLong(),
                    height = resolution.targetHeight.toLong(),
                    sizeBytes = 0L,
                    bitrateKbps = resolution.targetBitrateKbps.toLong()
                )
            }
        }
    }

    private sealed interface SingleExportOutcome {
        data class Success(val exportResult: ExportResult) : SingleExportOutcome
        data class Failure(val error: Exception) : SingleExportOutcome
    }

    private suspend fun runMedia3Transformer(
        sourceUri: Uri,
        outputPath: String,
        targetHeight: Int,
        mainHandler: Handler,
        onPercent: (Int) -> Unit
    ): SingleExportOutcome = suspendCancellableCoroutine { cont: CancellableContinuation<SingleExportOutcome> ->
        var pollingRunnable: Runnable? = null

        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                pollingRunnable?.let { mainHandler.removeCallbacks(it) }
                if (cont.isActive) {
                    cont.resume(SingleExportOutcome.Success(exportResult))
                }
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                pollingRunnable?.let { mainHandler.removeCallbacks(it) }
                if (cont.isActive) {
                    cont.resume(SingleExportOutcome.Failure(exportException))
                }
            }
        }

        val mediaItem = MediaItem.fromUri(sourceUri)
        val editedMediaItem = EditedMediaItem.Builder(mediaItem)
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(Presentation.createForHeight(targetHeight))
                )
            )
            .build()

        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(listener)
            .build()

        val progressHolder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                if (!cont.isActive) return
                val state = transformer.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onPercent(progressHolder.progress.coerceIn(0, 100))
                }
                if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                    mainHandler.postDelayed(this, 350L)
                }
            }
        }
        pollingRunnable = runnable

        cont.invokeOnCancellation {
            mainHandler.post {
                pollingRunnable?.let { mainHandler.removeCallbacks(it) }
                transformer.cancel()
            }
        }

        try {
            transformer.start(editedMediaItem, outputPath)
            mainHandler.postDelayed(runnable, 250L)
        } catch (e: Exception) {
            pollingRunnable?.let { mainHandler.removeCallbacks(it) }
            if (cont.isActive) {
                cont.resume(SingleExportOutcome.Failure(e))
            }
        }
    }

    private fun estimateWidth(sourceWidth: Int, sourceHeight: Int, targetHeight: Int): Int {
        if (sourceWidth <= 0 || sourceHeight <= 0) {
            return when (targetHeight) {
                360 -> 640
                480 -> 854
                720 -> 1280
                1080 -> 1920
                else -> (targetHeight * 16) / 9
            }
        }
        val raw = (sourceWidth.toDouble() / sourceHeight.toDouble()) * targetHeight
        val even = ((raw.toInt() + 1) / 2) * 2
        return even.coerceAtLeast(2)
    }
}

package com.example.media

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.example.data.VideoResolution

data class AbrTelemetry(
    val estimatedBandwidthKbps: Int,
    val selectedResolution: VideoResolution,
    val stallCount: Int,
    val isAutoAbr: Boolean
)

class AdaptiveBitrateController(private val context: Context) {

    @OptIn(UnstableApi::class)
    fun createAbrTrackSelector(): DefaultTrackSelector {
        val factory = AdaptiveTrackSelection.Factory()
        return DefaultTrackSelector(context, factory).apply {
            parameters = buildUponParameters()
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .setAllowVideoNonSeamlessAdaptiveness(true)
                .build()
        }
    }

    @OptIn(UnstableApi::class)
    fun applyTrackSelectorCap(
        trackSelector: DefaultTrackSelector,
        manualResolution: VideoResolution?
    ) {
        val builder = trackSelector.buildUponParameters()
        if (manualResolution == null) {
            builder.clearVideoSizeConstraints()
                .setMaxVideoBitrate(Int.MAX_VALUE)
        } else {
            val maxW = ((manualResolution.targetHeight * 16) / 9).coerceAtLeast(640)
            builder.setMaxVideoSize(maxW, manualResolution.targetHeight)
                .setMaxVideoBitrate(manualResolution.targetBitrateKbps * 1000)
        }
        trackSelector.parameters = builder.build()
    }

    fun estimateDownstreamBandwidthKbps(): Int {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork ?: return 3200
            val caps = cm.getNetworkCapabilities(network) ?: return 3200
            val rawKbps = caps.linkDownstreamBandwidthKbps
            if (rawKbps > 0) {
                rawKbps
            } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) {
                12_000
            } else {
                3200
            }
        } catch (_: Exception) {
            3200
        }
    }

    fun pickOptimalResolution(
        availableResolutions: List<VideoResolution>,
        estimatedBandwidthKbps: Int,
        stallCount: Int
    ): VideoResolution {
        if (availableResolutions.isEmpty()) return VideoResolution.P720
        val sorted = availableResolutions.sortedBy { it.targetHeight }

        // Step down effective bandwidth if buffering stalls occurred
        val penaltyFactor = when {
            stallCount >= 3 -> 0.35
            stallCount == 2 -> 0.55
            stallCount == 1 -> 0.75
            else -> 1.0
        }
        val effectiveKbps = (estimatedBandwidthKbps * penaltyFactor).toInt()

        val ideal = when {
            effectiveKbps >= 5500 -> VideoResolution.P1080
            effectiveKbps >= 2800 -> VideoResolution.P720
            effectiveKbps >= 1500 -> VideoResolution.P480
            else -> VideoResolution.P360
        }

        // Choose highest available resolution <= ideal, or lowest available if none smaller
        return sorted.lastOrNull { it.targetHeight <= ideal.targetHeight } ?: sorted.first()
    }
}

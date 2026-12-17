package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.AccessMode
import com.example.data.SecurityUtils
import com.example.data.VariantStatus
import com.example.data.VideoAsset
import com.example.data.VideoResolution
import com.example.ui.ActiveTranscodeJob
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaElevated
import com.example.ui.theme.CinemaSlate
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StudioAmber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoVaultCard(
    video: VideoAsset,
    thumbnailFile: File?,
    isOwner: Boolean,
    onPlayClick: () -> Unit,
    onShareClick: (() -> Unit)? = null,
    onDownloadClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val expired = video.isExpired()
    Surface(
        color = CinemaSlate,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(
            1.dp,
            if (video.linkRevoked || expired) CrimsonAlert.copy(alpha = 0.4f) else CinemaBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onPlayClick)
            .testTag("video_card_${video.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top Thumbnail Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp)
                    .background(ObsidianBlack)
            ) {
                if (thumbnailFile != null) {
                    AsyncImage(
                        model = thumbnailFile,
                        contentDescription = video.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF0B2436))
                                )
                            )
                    )
                }

                // Cinema gradient overlay
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.2f),
                                    Color.Transparent,
                                    ObsidianBlack.copy(alpha = 0.85f)
                                )
                            )
                        )
                )

                // Format extension badge (top-left)
                Surface(
                    color = ObsidianBlack.copy(alpha = 0.8f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = ".${video.originalExtension.uppercase(Locale.ROOT)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // Visibility badge (top-right)
                AccessModeBadge(
                    accessMode = video.parsedAccessMode,
                    linkRevoked = video.linkRevoked,
                    expired = expired,
                    passwordProtected = video.passwordProtected,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                )

                // Center Play Icon
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(ElectricCyan.copy(alpha = 0.9f))
                        .border(2.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "เล่นวิดีโอ",
                        tint = ObsidianBlack,
                        modifier = Modifier.size(30.dp)
                    )
                }

                // Bottom Duration & Views
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Visibility,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${video.viewCount} ครั้ง",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                    if (video.durationMs > 0L) {
                        Surface(
                            color = ObsidianBlack.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = SecurityUtils.formatDuration(video.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Card Body
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

                val sizeText = if (video.originalSizeBytes > 0L) {
                    SecurityUtils.formatBytes(video.originalSizeBytes)
                } else {
                    "Cloud Stream"
                }
                val ownerLine = if (isOwner) {
                    "$sizeText • ${video.parsedTranscodeStatus.labelTh}"
                } else {
                    "โดย ${video.ownerName.ifBlank { video.ownerEmail }} • $sizeText"
                }
                Text(
                    text = ownerLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (video.expiresAt != null) {
                    val fmt = SimpleDateFormat("dd MMM yy HH:mm", Locale("th", "TH"))
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = if (expired) CrimsonAlert else StudioAmber,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (expired) "ลิงก์หมดอายุแล้ว (${fmt.format(video.expiresAt.toDate())})"
                            else "หมดอายุ: ${fmt.format(video.expiresAt.toDate())}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (expired) CrimsonAlert else StudioAmber
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Resolution pills (360p-1080p)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VideoResolution.entries.forEach { res ->
                        val variant = video.variants[res.label]
                        val status = variant?.parsedStatus ?: VariantStatus.PENDING
                        val bg = when (status) {
                            VariantStatus.READY -> EmeraldReady.copy(alpha = 0.14f)
                            VariantStatus.PROCESSING -> ElectricCyan.copy(alpha = 0.14f)
                            VariantStatus.PENDING -> CinemaElevated
                            VariantStatus.FAILED -> CrimsonAlert.copy(alpha = 0.12f)
                        }
                        val fg = when (status) {
                            VariantStatus.READY -> EmeraldReady
                            VariantStatus.PROCESSING -> ElectricCyan
                            VariantStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                            VariantStatus.FAILED -> CrimsonAlert
                        }
                        Surface(
                            color = bg,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = res.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = fg,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (video.parsedAccessMode != AccessMode.PRIVATE) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (video.allowDownload) Icons.Filled.Download else Icons.Filled.Lock,
                            contentDescription = null,
                            tint = if (video.allowDownload) EmeraldReady else StudioAmber,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (video.allowDownload) "อนุญาตให้ดาวน์โหลด" else "ดูได้อย่างเดียว (ห้ามดาวน์โหลด)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (video.allowDownload) EmeraldReady else StudioAmber
                        )
                    }
                }

                if ((isOwner && (onShareClick != null || onDeleteClick != null)) || onDownloadClick != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onDownloadClick != null) {
                            Surface(
                                color = EmeraldReady.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, EmeraldReady.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onDownloadClick)
                                    .testTag("download_button_${video.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = "ดาวน์โหลดวิดีโอ",
                                        tint = EmeraldReady,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "ดาวน์โหลด",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = EmeraldReady
                                    )
                                }
                            }
                        }
                        if (isOwner && onShareClick != null) {
                            if (onDownloadClick != null) Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = ElectricCyan.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onShareClick)
                                    .testTag("share_button_${video.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = "จัดการสิทธิ์และแชร์",
                                        tint = ElectricCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "สิทธิ์ & แชร์",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ElectricCyan
                                    )
                                }
                            }
                        }
                        if (isOwner && onDeleteClick != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            IconButton(
                                onClick = onDeleteClick,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("delete_button_${video.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "ลบวิดีโอ",
                                    tint = CrimsonAlert
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AccessModeBadge(
    accessMode: AccessMode,
    linkRevoked: Boolean,
    expired: Boolean,
    passwordProtected: Boolean,
    modifier: Modifier = Modifier
) {
    val (label, icon, tint) = when {
        linkRevoked -> Triple("ระงับลิงก์", Icons.Filled.Block, CrimsonAlert)
        expired -> Triple("หมดอายุ", Icons.Filled.Schedule, CrimsonAlert)
        accessMode == AccessMode.PUBLIC -> Triple("สาธารณะ", Icons.Filled.Public, EmeraldReady)
        accessMode == AccessMode.UNLISTED -> Triple("เฉพาะผู้มีลิงก์", Icons.Filled.Link, ElectricCyan)
        accessMode == AccessMode.RESTRICTED -> Triple("เฉพาะบัญชีอนุญาต", Icons.Filled.Group, StudioAmber)
        else -> Triple("ส่วนตัว", Icons.Filled.Lock, Color(0xFF94A3B8))
    }

    Surface(
        color = ObsidianBlack.copy(alpha = 0.82f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
            if (passwordProtected && !linkRevoked && !expired) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "ป้องกันด้วยรหัสผ่าน",
                    tint = StudioAmber,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
fun BackgroundTranscodeBanner(
    job: ActiveTranscodeJob,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CinemaSlate,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth().testTag("transcode_banner_${job.videoId}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Sync,
                        contentDescription = "กำลังแปลงวิดีโอเบื้องหลัง",
                        tint = ElectricCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "กำลังแปลงไฟล์: ${job.title}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "ความละเอียด ${job.currentResolution} (${job.completedCount}/${job.totalCount}) • ${job.percent}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan
                        )
                    }
                }
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.size(48.dp).testTag("cancel_transcode_${job.videoId}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "ยกเลิกการแปลงไฟล์",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (job.percent / 100f).coerceIn(0f, 1f) },
                color = ElectricCyan,
                trackColor = CinemaElevated,
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp))
            )
        }
    }
}

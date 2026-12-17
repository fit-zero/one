package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AccessMode
import com.example.data.SecurityUtils
import com.example.data.UiState
import com.example.data.VideoAsset
import com.example.ui.ActiveTranscodeJob
import com.example.ui.components.BackgroundTranscodeBanner
import com.example.ui.components.VideoVaultCard
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaElevated
import com.example.ui.theme.CinemaSlate
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StudioAmber
import java.io.File

@Composable
fun VaultHomeScreen(
    myVideosState: UiState<List<VideoAsset>>,
    activeTranscodeJobs: List<ActiveTranscodeJob>,
    vaultBytes: Long,
    resolveThumbnail: (String) -> File?,
    onUploadClick: () -> Unit,
    onPlayVideo: (VideoAsset) -> Unit,
    onShareVideo: (VideoAsset) -> Unit,
    onDeleteVideo: (VideoAsset) -> Unit,
    onDownloadVideo: (VideoAsset) -> Unit = {},
    onCancelTranscode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf<AccessMode?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))

            // Cinema Header Summary Card
            val videoCount = (myVideosState as? UiState.Success)?.data?.size ?: 0
            Surface(
                color = CinemaSlate,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, CinemaBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    CinemaSlate,
                                    ElectricCyan.copy(alpha = 0.08f)
                                )
                            )
                        )
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "คลังวิดีโอคลาวด์ของคุณ",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "รองรับทุกสกุลไฟล์วิดีโอ • ปรับ 360p–1080p ได้ตามต้องการ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VaultStatPill(
                            icon = Icons.Filled.VideoLibrary,
                            label = "$videoCount ไฟล์",
                            tint = ElectricCyan
                        )
                        VaultStatPill(
                            icon = Icons.Filled.Storage,
                            label = SecurityUtils.formatBytes(vaultBytes),
                            tint = StudioAmber
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("ค้นหาชื่อวิดีโอหรือสกุลไฟล์ (.mp4, .mkv, .mov...)") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_search_input")
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedFilter == null,
                    onClick = { selectedFilter = null },
                    label = { Text("ทั้งหมด") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                        selectedLabelColor = ElectricCyan
                    ),
                    modifier = Modifier.testTag("filter_all")
                )
                AccessMode.entries.forEach { mode ->
                    FilterChip(
                        selected = selectedFilter == mode,
                        onClick = { selectedFilter = mode },
                        label = { Text(mode.titleTh) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("filter_${mode.code}")
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            activeTranscodeJobs.forEach { job ->
                BackgroundTranscodeBanner(
                    job = job,
                    onCancel = { onCancelTranscode(job.videoId) }
                )
                Spacer(Modifier.height(8.dp))
            }

            when (myVideosState) {
                is UiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = ElectricCyan)
                    }
                }

                is UiState.Error -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            color = CrimsonAlert.copy(alpha = 0.14f),
                            shape = MaterialTheme.shapes.large,
                            border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = myVideosState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CrimsonAlert,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                }

                is UiState.Success -> {
                    val filtered = remember(myVideosState.data, searchQuery, selectedFilter) {
                        val q = searchQuery.trim().lowercase()
                        myVideosState.data.filter { video ->
                            val matchesMode = selectedFilter == null || video.parsedAccessMode == selectedFilter
                            val matchesQuery = q.isEmpty() ||
                                video.title.lowercase().contains(q) ||
                                video.originalExtension.lowercase().contains(q)
                            matchesMode && matchesQuery
                        }
                    }

                    if (filtered.isEmpty()) {
                        VaultEmptyState(
                            hasAnyVideos = myVideosState.data.isNotEmpty(),
                            onUploadClick = onUploadClick
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filtered, key = { it.id }) { video ->
                                VideoVaultCard(
                                    video = video,
                                    thumbnailFile = resolveThumbnail(video.id),
                                    isOwner = true,
                                    onPlayClick = { onPlayVideo(video) },
                                    onShareClick = { onShareVideo(video) },
                                    onDownloadClick = { onDownloadVideo(video) },
                                    onDeleteClick = { onDeleteVideo(video) }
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
private fun VaultStatPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = CinemaElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun VaultEmptyState(
    hasAnyVideos: Boolean,
    onUploadClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_vault),
            contentDescription = "คลังวิดีโอว่างเปล่า",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 220.dp, height = 165.dp)
                .clip(MaterialTheme.shapes.large)
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = if (hasAnyVideos) "ไม่พบวิดีโอที่ตรงกับคำค้นหา" else "ยังไม่มีวิดีโอใน Cloud Vault",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (hasAnyVideos) {
                "ลองล้างคำค้นหาหรือเลือกตัวกรองสิทธิ์การมองเห็นอื่น"
            } else {
                "อัปโหลดไฟล์วิดีโอ (.mp4, .mkv, .mov, .avi, .webm...) เพื่อจัดเก็บ แชร์ลิงก์แบบปลอดภัย และปรับความชัด 360p–1080p"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!hasAnyVideos) {
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onUploadClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBlack
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.height(48.dp).testTag("empty_upload_button")
            ) {
                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "อัปโหลดวิดีโอแรก",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

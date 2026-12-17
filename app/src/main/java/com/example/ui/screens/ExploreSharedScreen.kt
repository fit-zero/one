package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.UiState
import com.example.data.VideoAsset
import com.example.ui.ShareResolutionGate
import com.example.ui.components.VideoVaultCard
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaSlate
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StudioAmber
import java.io.File

@Composable
fun ExploreSharedScreen(
    publicVideosState: UiState<List<VideoAsset>>,
    sharedWithMeState: UiState<List<VideoAsset>>,
    shareGate: ShareResolutionGate,
    currentUserId: String,
    resolveThumbnail: (String) -> File?,
    onResolveShareInput: (String) -> Unit,
    onSubmitSharePassword: (VideoAsset, String) -> Unit,
    onDismissShareGate: () -> Unit,
    onPlayVideo: (VideoAsset) -> Unit,
    onDownloadVideo: (VideoAsset) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var shareInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedSubTab by remember { mutableIntStateOf(0) } // 0 = Public Explore, 1 = Shared With Me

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

            // Share Link / Code Resolver Card
            Surface(
                color = CinemaSlate,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, CinemaBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "เปิดวิดีโอจากลิงก์หรือรหัสแชร์",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    OutlinedTextField(
                        value = shareInput,
                        onValueChange = { shareInput = it },
                        placeholder = { Text("วางลิงก์ https://streamvault.app/watch/... หรือรหัส SV...") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("share_code_input")
                    )
                    Button(
                        onClick = { onResolveShareInput(shareInput) },
                        enabled = shareInput.trim().length >= 6 && shareGate !is ShareResolutionGate.Loading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = ObsidianBlack
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("resolve_share_button")
                    ) {
                        if (shareGate is ShareResolutionGate.Loading) {
                            CircularProgressIndicator(
                                color = ObsidianBlack,
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "ตรวจสอบสิทธิ์และเปิดดู",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Sub-tabs: Public Explore vs Shared With Me
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = selectedSubTab == 0,
                    onClick = { selectedSubTab = 0 },
                    leadingIcon = { Icon(Icons.Filled.Public, null, Modifier.size(16.dp)) },
                    label = { Text("ค้นหาวิดีโอสาธารณะ") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldReady.copy(alpha = 0.2f),
                        selectedLabelColor = EmeraldReady
                    ),
                    modifier = Modifier.weight(1f).testTag("tab_public_explore")
                )
                FilterChip(
                    selected = selectedSubTab == 1,
                    onClick = { selectedSubTab = 1 },
                    leadingIcon = { Icon(Icons.Filled.Group, null, Modifier.size(16.dp)) },
                    label = { Text("แชร์เฉพาะบัญชีฉัน") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioAmber.copy(alpha = 0.2f),
                        selectedLabelColor = StudioAmber
                    ),
                    modifier = Modifier.weight(1f).testTag("tab_shared_with_me")
                )
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("ค้นหาชื่อวิดีโอหรือชื่อผู้เผยแพร่...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("explore_search_input")
            )

            Spacer(Modifier.height(10.dp))

            val activeState = if (selectedSubTab == 0) publicVideosState else sharedWithMeState
            when (activeState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ElectricCyan)
                    }
                }

                is UiState.Error -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = activeState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CrimsonAlert
                        )
                    }
                }

                is UiState.Success -> {
                    val filtered = remember(activeState.data, searchQuery) {
                        val q = searchQuery.trim().lowercase()
                        activeState.data.filter { v ->
                            q.isEmpty() ||
                                v.title.lowercase().contains(q) ||
                                v.ownerName.lowercase().contains(q) ||
                                v.ownerEmail.lowercase().contains(q)
                        }
                    }
                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (selectedSubTab == 0) {
                                    "ยังไม่มีวิดีโอสาธารณะที่ตรงกับคำค้นหา"
                                } else {
                                    "ยังไม่มีวิดีโอที่ผู้อื่นแชร์เฉพาะบัญชีอีเมลของคุณ"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filtered, key = { it.id }) { video ->
                                VideoVaultCard(
                                    video = video,
                                    thumbnailFile = resolveThumbnail(video.id),
                                    isOwner = video.ownerId == currentUserId,
                                    onPlayClick = { onPlayVideo(video) },
                                    onDownloadClick = if (video.allowDownload || video.ownerId == currentUserId) {
                                        { onDownloadVideo(video) }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Share Password Prompt & Denial Dialogs
    when (shareGate) {
        is ShareResolutionGate.PasswordRequired -> {
            var passwordInput by remember(shareGate.video.id) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = onDismissShareGate,
                containerColor = CinemaSlate,
                icon = {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = StudioAmber)
                },
                title = {
                    Text("วิดีโอนี้ป้องกันด้วยรหัสผ่าน")
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "กรุณากรอกรหัสผ่านเพื่อรับชม \"${shareGate.video.title}\"",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text("รหัสผ่าน") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            isError = shareGate.error != null,
                            modifier = Modifier.fillMaxWidth().testTag("share_gate_password_input")
                        )
                        shareGate.error?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = CrimsonAlert
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onSubmitSharePassword(shareGate.video, passwordInput) },
                        enabled = passwordInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = ObsidianBlack
                        ),
                        modifier = Modifier.testTag("share_gate_unlock_button")
                    ) {
                        Text("ปลดล็อกและเล่น")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismissShareGate) {
                        Text("ยกเลิก")
                    }
                }
            )
        }

        is ShareResolutionGate.Denied -> {
            AlertDialog(
                onDismissRequest = onDismissShareGate,
                containerColor = CinemaSlate,
                title = { Text("ไม่สามารถเข้าถึงวิดีโอได้") },
                text = {
                    Text(
                        text = shareGate.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CrimsonAlert
                    )
                },
                confirmButton = {
                    OutlinedButton(onClick = onDismissShareGate) {
                        Text("ตกลง")
                    }
                }
            )
        }

        else -> Unit
    }
}

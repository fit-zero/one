package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import com.example.ai.VideoAiState
import com.example.data.AccessMode
import com.example.data.SecurityUtils
import com.example.data.VideoValidationResult
import com.example.ui.PendingLocalUpload
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaElevated
import com.example.ui.theme.CinemaSlate
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StudioAmber

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UploadVideoSheet(
    aiState: VideoAiState = VideoAiState.Idle,
    onAnalyzeWithAi: (title: String, ext: String, mode: AccessMode, hasPass: Boolean, hasExp: Boolean, allowDownload: Boolean) -> Unit = { _, _, _, _, _, _ -> },
    onResetAi: () -> Unit = {},
    onDismiss: () -> Unit,
    validateVideo: (Uri) -> VideoValidationResult,
    onStartLocalUpload: (
        upload: PendingLocalUpload,
        title: String,
        description: String?,
        accessMode: AccessMode,
        allowedEmails: List<String>,
        password: String?,
        expiryMillis: Long?,
        allowDownload: Boolean
    ) -> Unit,
    onAddRemoteStream: (
        title: String,
        url: String,
        description: String?,
        accessMode: AccessMode,
        allowedEmails: List<String>,
        password: String?,
        expiryMillis: Long?,
        allowDownload: Boolean
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LocalContext.current

    var isRemoteMode by remember { mutableStateOf(false) }
    var pendingUpload by remember { mutableStateOf<PendingLocalUpload?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var remoteUrl by remember { mutableStateOf("") }

    var accessMode by remember { mutableStateOf(AccessMode.PRIVATE) }
    var emailInput by remember { mutableStateOf("") }
    val allowedEmails = remember { mutableStateListOf<String>() }

    var passwordEnabled by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var selectedExpiryHours by remember { mutableStateOf<Int?>(null) }
    var allowDownload by remember { mutableStateOf(false) }

    fun handlePickedUri(uri: Uri?) {
        if (uri == null) return
        when (val result = validateVideo(uri)) {
            is VideoValidationResult.Valid -> {
                validationError = null
                pendingUpload = PendingLocalUpload(uri, result.file)
                if (title.isBlank()) {
                    title = result.file.titleWithoutExt
                }
            }
            is VideoValidationResult.Invalid -> {
                pendingUpload = null
                validationError = result.reasonTh
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> handlePickedUri(uri) }
    )

    val allVideoFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> handlePickedUri(uri) }
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CinemaSlate
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "อัปโหลดวิดีโอเข้า Cloud Vault",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Source mode selector
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = !isRemoteMode,
                    onClick = { isRemoteMode = false },
                    label = { Text("ไฟล์วิดีโอจากเครื่อง") },
                    leadingIcon = { Icon(Icons.Filled.VideoLibrary, null, Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                        selectedLabelColor = ElectricCyan
                    ),
                    modifier = Modifier.weight(1f).testTag("upload_mode_local")
                )
                FilterChip(
                    selected = isRemoteMode,
                    onClick = { isRemoteMode = true },
                    label = { Text("ลิงก์สตรีมมิ่ง URL") },
                    leadingIcon = { Icon(Icons.Filled.Link, null, Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                        selectedLabelColor = ElectricCyan
                    ),
                    modifier = Modifier.weight(1f).testTag("upload_mode_remote")
                )
            }

            if (!isRemoteMode) {
                // Zero-permission Pickers for all video formats
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f).testTag("pick_gallery_video_button")
                    ) {
                        Icon(Icons.Filled.VideoLibrary, null, Modifier.size(18.dp), tint = ElectricCyan)
                        Spacer(Modifier.width(6.dp))
                        Text("แกลเลอรี", color = ElectricCyan)
                    }
                    OutlinedButton(
                        onClick = {
                            allVideoFilesLauncher.launch(arrayOf("video/*"))
                        },
                        border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f).testTag("pick_all_video_files_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp), tint = StudioAmber)
                        Spacer(Modifier.width(6.dp))
                        Text("ทุกสกุลไฟล์", color = StudioAmber)
                    }
                }

                validationError?.let { err ->
                    Surface(
                        color = CrimsonAlert.copy(alpha = 0.14f),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonAlert,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                pendingUpload?.let { picked ->
                    Surface(
                        color = CinemaElevated,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "เลือกไฟล์แล้ว: ${picked.validated.displayName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "สกุล .${picked.validated.extension.uppercase()} • ${picked.validated.mimeType} • ${SecurityUtils.formatBytes(picked.validated.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan
                            )
                        }
                    }
                }

                // Automatic WorkManager 360p-1080p transcode info
                Surface(
                    color = ElectricCyan.copy(alpha = 0.1f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Filled.HighQuality, null, tint = ElectricCyan, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "หลังอัปโหลด ระบบประมวลผลเบื้องหลัง (WorkManager) จะแปลงไฟล์เป็น 360p, 480p, 720p และ 1080p อัตโนมัติเพื่อรองรับ Adaptive Streaming",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            } else {
                OutlinedTextField(
                    value = remoteUrl,
                    onValueChange = { remoteUrl = it },
                    label = { Text("URL สตรีมมิ่งวิดีโอ (HLS .m3u8 หรือ .mp4)") },
                    placeholder = { Text("https://example.com/video/master.m3u8") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("remote_stream_url_input")
                )
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("ชื่อวิดีโอ") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("upload_title_input")
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("รายละเอียดเพิ่มเติม (ไม่บังคับ)") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            // Gemini AI Metadata Helper
            val pickedExt = pendingUpload?.validated?.extension ?: "mp4"
            OutlinedButton(
                onClick = {
                    onAnalyzeWithAi(
                        title.ifBlank { pendingUpload?.validated?.titleWithoutExt ?: "วิดีโอใหม่" },
                        pickedExt,
                        accessMode,
                        passwordEnabled && password.isNotBlank(),
                        selectedExpiryHours != null,
                        allowDownload
                    )
                },
                enabled = (title.isNotBlank() || pendingUpload != null) && aiState !is VideoAiState.Loading,
                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth().testTag("upload_ai_assist_button")
            ) {
                if (aiState is VideoAiState.Loading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ElectricCyan)
                    Spacer(Modifier.width(8.dp))
                    Text("Gemini AI กำลังช่วยร่างข้อมูล...", color = ElectricCyan)
                } else {
                    Icon(Icons.Filled.AutoAwesome, null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("ให้ Gemini AI ช่วยเขียนคำอธิบายและแนะนำสิทธิ์", color = ElectricCyan)
                }
            }

            when (aiState) {
                is VideoAiState.Success -> {
                    Surface(
                        color = CinemaElevated,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, EmeraldReady.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("คำแนะนำจาก Gemini AI", style = MaterialTheme.typography.labelMedium, color = EmeraldReady)
                            Text(aiState.briefing.suggestedDescription, style = MaterialTheme.typography.bodySmall)
                            if (aiState.briefing.securityAdvice.isNotBlank()) {
                                Text("ความปลอดภัย: ${aiState.briefing.securityAdvice}", style = MaterialTheme.typography.labelSmall, color = StudioAmber)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        if (aiState.briefing.suggestedTitle.isNotBlank()) {
                                            title = aiState.briefing.suggestedTitle
                                        }
                                        if (aiState.briefing.suggestedDescription.isNotBlank()) {
                                            description = aiState.briefing.suggestedDescription
                                        }
                                        onResetAi()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("ใช้ชื่อ & คำอธิบายนี้")
                                }
                            }
                        }
                    }
                }
                is VideoAiState.Error -> {
                    Surface(
                        color = CrimsonAlert.copy(alpha = 0.14f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(aiState.message, style = MaterialTheme.typography.bodySmall, color = CrimsonAlert, modifier = Modifier.padding(10.dp))
                    }
                }
                else -> Unit
            }

            // 4-Tier Visibility Selector
            Text(
                text = "สิทธิ์การมองเห็น",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccessMode.entries.forEach { mode ->
                    FilterChip(
                        selected = accessMode == mode,
                        onClick = { accessMode = mode },
                        label = { Text(mode.titleTh) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("upload_access_${mode.code}")
                    )
                }
            }
            Text(
                text = accessMode.descriptionTh,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (accessMode == AccessMode.RESTRICTED) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = { emailInput = it },
                        label = { Text("เพิ่มอีเมลบัญชี Google ที่อนุญาต") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("upload_email_input")
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            val clean = emailInput.trim().lowercase()
                            if (clean.contains("@") && clean !in allowedEmails && allowedEmails.size < 20) {
                                allowedEmails.add(clean)
                                emailInput = ""
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "เพิ่มอีเมล", tint = ElectricCyan)
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allowedEmails.forEach { email ->
                        InputChip(
                            selected = true,
                            onClick = { allowedEmails.remove(email) },
                            label = { Text(email) },
                            trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(14.dp)) }
                        )
                    }
                }
            }

            if (accessMode != AccessMode.PRIVATE) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ตั้งรหัสผ่านก่อนดู", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "เข้ารหัสด้วย SHA-256 ก่อนบันทึกขึ้น Cloud",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = passwordEnabled,
                        onCheckedChange = { passwordEnabled = it }
                    )
                }
                if (passwordEnabled) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("รหัสผ่านสำหรับลิงก์") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("upload_password_input")
                    )
                }

                Text(
                    text = "วันหมดอายุของลิงก์",
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val presets = listOf(null to "ไม่มีกำหนด", 1 to "1 ชม.", 24 to "24 ชม.", 168 to "7 วัน", 720 to "30 วัน")
                    presets.forEach { (hours, label) ->
                        FilterChip(
                            selected = selectedExpiryHours == hours,
                            onClick = { selectedExpiryHours = hours },
                            label = { Text(label) }
                        )
                    }
                }

                Text(
                    text = "สิทธิ์การรับชมและดาวน์โหลด",
                    style = MaterialTheme.typography.titleSmall
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = !allowDownload,
                        onClick = { allowDownload = false },
                        leadingIcon = { Icon(Icons.Filled.Visibility, null, Modifier.size(16.dp)) },
                        label = { Text("ดูได้อย่างเดียว") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioAmber.copy(alpha = 0.2f),
                            selectedLabelColor = StudioAmber
                        ),
                        modifier = Modifier.weight(1f).testTag("upload_view_only_chip")
                    )
                    FilterChip(
                        selected = allowDownload,
                        onClick = { allowDownload = true },
                        leadingIcon = { Icon(Icons.Filled.Download, null, Modifier.size(16.dp)) },
                        label = { Text("อนุญาตดาวน์โหลด") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldReady.copy(alpha = 0.2f),
                            selectedLabelColor = EmeraldReady
                        ),
                        modifier = Modifier.weight(1f).testTag("upload_allow_download_chip")
                    )
                }
            }

            val canSubmit = if (isRemoteMode) {
                remoteUrl.trim().startsWith("https://") && title.isNotBlank()
            } else {
                pendingUpload != null && title.isNotBlank()
            }

            Button(
                onClick = {
                    val expiryMs = selectedExpiryHours?.let { System.currentTimeMillis() + it * 3600_000L }
                    val cleanPass = password.takeIf { passwordEnabled && it.isNotBlank() }
                    val effectiveDownload = accessMode != AccessMode.PRIVATE && allowDownload
                    if (isRemoteMode) {
                        onAddRemoteStream(
                            title.trim(),
                            remoteUrl.trim(),
                            description.trim().ifBlank { null },
                            accessMode,
                            allowedEmails.toList(),
                            cleanPass,
                            expiryMs,
                            effectiveDownload
                        )
                    } else {
                        pendingUpload?.let { upload ->
                            onStartLocalUpload(
                                upload,
                                title.trim(),
                                description.trim().ifBlank { null },
                                accessMode,
                                allowedEmails.toList(),
                                cleanPass,
                                expiryMs,
                                effectiveDownload
                            )
                        }
                    }
                    onResetAi()
                    onDismiss()
                },
                enabled = canSubmit,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBlack
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("confirm_upload_button")
            ) {
                Icon(Icons.Filled.CloudUpload, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isRemoteMode) "บันทึกลิงก์สตรีมมิ่ง" else "อัปโหลดเข้า Cloud Vault",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

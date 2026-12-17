package com.example.ui.components

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.AccessLogEntry
import com.example.data.AccessMode
import com.example.data.VideoAsset
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaElevated
import com.example.ui.theme.CinemaSlate
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StudioAmber
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShareAccessSheet(
    video: VideoAsset,
    accessLogs: List<AccessLogEntry>,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        accessMode: AccessMode,
        allowedEmails: List<String>,
        passwordEnabled: Boolean,
        newPassword: String?,
        newExpiryMillis: Long?,
        clearExpiry: Boolean,
        linkRevoked: Boolean
    ) -> Unit,
    onToggleRevoked: () -> Unit,
    onRotateLink: () -> Unit,
    onRequeueTranscode: (() -> Unit)? = null,
    onCopiedMessage: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var title by remember(video.id) { mutableStateOf(video.title) }
    var accessMode by remember(video.id) { mutableStateOf(video.parsedAccessMode) }
    var emailInput by remember { mutableStateOf("") }
    var emailError by remember { mutableStateOf<String?>(null) }
    val allowedEmails = remember(video.id) {
        mutableStateListOf<String>().apply { addAll(video.allowedEmails) }
    }
    var passwordEnabled by remember(video.id) { mutableStateOf(video.passwordProtected) }
    var newPassword by remember { mutableStateOf("") }
    var customExpiryMillis by remember(video.id) { mutableStateOf(video.expiresAt?.toDate()?.time) }
    var clearExpiry by remember { mutableStateOf(false) }

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale("th", "TH")) }

    fun openCustomDateTimePicker() {
        val cal = Calendar.getInstance().apply {
            customExpiryMillis?.let { timeInMillis = it }
        }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        val picked = Calendar.getInstance().apply {
                            set(year, month, day, hour, minute, 0)
                        }
                        if (picked.timeInMillis > System.currentTimeMillis()) {
                            customExpiryMillis = picked.timeInMillis
                            clearExpiry = false
                        } else {
                            onCopiedMessage("กรุณาเลือกวันและเวลาหมดอายุในอนาคต")
                        }
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    true
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).apply {
            datePicker.minDate = System.currentTimeMillis()
        }.show()
    }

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
                text = "จัดการสิทธิ์และความปลอดภัยลิงก์",
                style = MaterialTheme.typography.headlineSmall
            )

            // Share Link Box
            Surface(
                color = CinemaElevated,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, if (video.linkRevoked) CrimsonAlert.copy(0.5f) else CinemaBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "รหัสแชร์: ${video.shareCode}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = video.shareWebLink(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(video.shareWebLink()))
                                onCopiedMessage("คัดลอกลิงก์แชร์แล้ว")
                            },
                            modifier = Modifier.weight(1f).testTag("copy_share_link_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("คัดลอก")
                        }
                        OutlinedButton(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "รับชมวิดีโอ \"${video.title}\" บน StreamVault:\n${video.shareWebLink()}\nรหัสแชร์: ${video.shareCode}"
                                    )
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "แชร์ลิงก์วิดีโอ"))
                            },
                            modifier = Modifier.weight(1f).testTag("system_share_link_button")
                        ) {
                            Icon(Icons.Filled.Share, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("แชร์ลิงก์")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = onRotateLink,
                        border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth().testTag("rotate_share_link_button")
                    ) {
                        Icon(Icons.Filled.Refresh, null, Modifier.size(16.dp), tint = StudioAmber)
                        Spacer(Modifier.width(6.dp))
                        Text("สร้างลิงก์แชร์ใหม่ (ยกเลิกลิงก์เดิม)", color = StudioAmber)
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("ชื่อวิดีโอ") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // 4-Tier Visibility Selector
            Text("สิทธิ์การมองเห็น", style = MaterialTheme.typography.titleSmall)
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
                        modifier = Modifier.testTag("sheet_access_${mode.code}")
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
                        onValueChange = {
                            emailInput = it
                            emailError = null
                        },
                        label = { Text("เพิ่มอีเมลบัญชีที่อนุญาต") },
                        isError = emailError != null,
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("sheet_email_input")
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            val clean = emailInput.trim().lowercase()
                            when {
                                !clean.contains("@") || !clean.contains(".") -> {
                                    emailError = "กรุณากรอกรูปแบบอีเมลให้ถูกต้อง"
                                }
                                clean in allowedEmails -> {
                                    emailError = "อีเมลนี้อยู่ในรายการแล้ว"
                                }
                                allowedEmails.size >= 20 -> {
                                    emailError = "เพิ่มได้สูงสุด 20 บัญชีต่อวิดีโอ"
                                }
                                else -> {
                                    allowedEmails.add(clean)
                                    emailInput = ""
                                    emailError = null
                                }
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "เพิ่มอีเมล", tint = ElectricCyan)
                    }
                }
                emailError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = CrimsonAlert
                    )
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

            // Password protection
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Lock, null, tint = StudioAmber, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("ตั้งรหัสผ่านก่อนดู", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (video.passwordProtected) "เปิดใช้งานรหัสผ่านอยู่แล้ว (กรอกใหม่เพื่อเปลี่ยน)"
                            else "บังคับให้ผู้รับกรอกรหัสผ่านก่อนสตรีม",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = passwordEnabled,
                    onCheckedChange = { passwordEnabled = it },
                    modifier = Modifier.testTag("sheet_password_switch")
                )
            }
            if (passwordEnabled) {
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text(if (video.passwordProtected) "รหัสผ่านใหม่ (เว้นว่างเพื่อใช้รหัสเดิม)" else "กำหนดรหัสผ่าน") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("sheet_password_input")
                )
            }

            // Expiration settings
            Text("กำหนดวันหมดอายุของลิงก์", style = MaterialTheme.typography.titleSmall)
            Text(
                text = when {
                    clearExpiry || customExpiryMillis == null -> "สถานะปัจจุบัน: ไม่มีวันหมดอายุ"
                    else -> "หมดอายุวันที่: ${dateFormatter.format(Date(customExpiryMillis!!))}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = StudioAmber
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = clearExpiry || customExpiryMillis == null,
                    onClick = {
                        customExpiryMillis = null
                        clearExpiry = true
                    },
                    label = { Text("ไม่มีกำหนด") }
                )
                listOf(1 to "1 ชม.", 24 to "24 ชม.", 168 to "7 วัน", 720 to "30 วัน").forEach { (hrs, lbl) ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            customExpiryMillis = System.currentTimeMillis() + hrs * 3600_000L
                            clearExpiry = false
                        },
                        label = { Text(lbl) }
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = { openCustomDateTimePicker() },
                    leadingIcon = { Icon(Icons.Filled.Event, null, Modifier.size(16.dp)) },
                    label = { Text("กำหนดวัน-เวลาเอง") }
                )
            }

            // Instant revoke toggle
            OutlinedButton(
                onClick = onToggleRevoked,
                border = BorderStroke(1.dp, if (video.linkRevoked) EmeraldReady else CrimsonAlert),
                modifier = Modifier.fillMaxWidth().testTag("revoke_link_button")
            ) {
                Icon(
                    imageVector = if (video.linkRevoked) Icons.Filled.CheckCircle else Icons.Filled.Block,
                    contentDescription = null,
                    tint = if (video.linkRevoked) EmeraldReady else CrimsonAlert,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (video.linkRevoked) "เปิดใช้งานลิงก์อีกครั้ง" else "เพิกถอนลิงก์แชร์ทันที",
                    color = if (video.linkRevoked) EmeraldReady else CrimsonAlert
                )
            }

            if (onRequeueTranscode != null) {
                OutlinedButton(
                    onClick = onRequeueTranscode,
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth().testTag("requeue_transcode_button")
                ) {
                    Icon(Icons.Filled.Sync, null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("ประมวลผลความละเอียด 360p–1080p ใหม่", color = ElectricCyan)
                }
            }

            Button(
                onClick = {
                    onSave(
                        title.trim().ifBlank { video.title },
                        accessMode,
                        allowedEmails.toList(),
                        passwordEnabled,
                        newPassword.takeIf { it.isNotBlank() },
                        customExpiryMillis,
                        clearExpiry,
                        video.linkRevoked
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBlack
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_access_settings_button")
            ) {
                Text(
                    text = "บันทึกการตั้งค่าสิทธิ์",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }

            // Audit logs
            HorizontalDivider(color = CinemaBorder)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.History, null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "ประวัติการเข้าถึงล่าสุด (${accessLogs.size})",
                    style = MaterialTheme.typography.titleSmall
                )
            }
            if (accessLogs.isEmpty()) {
                Text(
                    text = "ยังไม่มีประวัติการเปิดชม",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                accessLogs.take(6).forEach { entry ->
                    val ts = entry.createdAt?.toDate()?.let { dateFormatter.format(it) } ?: "เมื่อสักครู่"
                    Surface(
                        color = CinemaElevated,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.viewerEmail.ifBlank { entry.viewerUid },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${entry.action} • ${entry.resolutionPlayed}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricCyan
                                )
                            }
                            Text(
                                text = ts,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

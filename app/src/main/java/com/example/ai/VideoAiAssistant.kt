package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File

private const val TAG = "VideoAiAssistant"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class VideoAiBriefing(
    val suggestedTitle: String,
    val suggestedDescription: String,
    val shareInviteMessage: String,
    val securityAdvice: String
)

sealed interface VideoAiState {
    data object Idle : VideoAiState
    data object Loading : VideoAiState
    data class Success(val briefing: VideoAiBriefing) : VideoAiState
    data class Error(val message: String) : VideoAiState
}

class VideoAiAssistant {

    private val briefingSchema = Schema.obj(
        properties = mapOf(
            "suggestedTitle" to Schema.string(
                description = "Concise, clear Thai video title suitable for cloud video sharing"
            ),
            "suggestedDescription" to Schema.string(
                description = "Helpful 1-2 sentence Thai summary describing the video content"
            ),
            "shareInviteMessage" to Schema.string(
                description = "Polite Thai invitation message for sharing the video link (do not include any password)"
            ),
            "securityAdvice" to Schema.string(
                description = "Short actionable Thai recommendation on password protection, expiration, and download vs view-only access"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = briefingSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Gemini model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateShareBriefing(
        title: String,
        extension: String,
        accessModeTh: String,
        passwordProtected: Boolean,
        hasExpiration: Boolean,
        allowDownload: Boolean,
        shareLink: String?,
        thumbnailFile: File?
    ): VideoAiBriefing {
        val decodedBitmap: Bitmap? = withContext(Dispatchers.IO) {
            if (thumbnailFile != null && thumbnailFile.exists() && thumbnailFile.length() in 1L..15_000_000L) {
                BitmapFactory.decodeFile(thumbnailFile.absolutePath)
            } else {
                null
            }
        }

        try {
            val promptText = buildString {
                appendLine("คุณเป็นผู้ช่วยอัจฉริยะของแอปฝากและแชร์วิดีโอ StreamVault")
                appendLine("กรุณาวิเคราะห์ข้อมูลวิดีโอ (และภาพตัวอย่างหากมี) แล้วตอบกลับเป็นภาษาไทย:")
                appendLine("- ชื่อวิดีโอเดิม: $title")
                appendLine("- สกุลไฟล์: .$extension")
                appendLine("- สิทธิ์การเข้าถึง: $accessModeTh")
                appendLine("- การป้องกันรหัสผ่าน: ${if (passwordProtected) "เปิดใช้งาน" else "ไม่ได้ตั้ง"}")
                appendLine("- วันหมดอายุลิงก์: ${if (hasExpiration) "กำหนดวันหมดอายุไว้แล้ว" else "ยังไม่กำหนด"}")
                appendLine("- สิทธิ์ดาวน์โหลด: ${if (allowDownload) "อนุญาตให้ดาวน์โหลด" else "ดูได้อย่างเดียว (View-Only)"}")
                if (!shareLink.isNullOrBlank()) {
                    appendLine("- ลิงก์สำหรับแชร์: $shareLink")
                }
                appendLine("ห้ามใส่รหัสผ่านจริงลงในข้อความเชิญ และให้คำแนะนำความปลอดภัยที่สอดคล้องกับการตั้งค่าปัจจุบัน")
            }

            val inputContent = content {
                if (decodedBitmap != null) {
                    image(decodedBitmap)
                }
                text(promptText)
            }

            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(inputContent).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                throw IllegalStateException("Gemini ไม่ได้ส่งข้อมูลกลับมา กรุณาลองใหม่อีกครั้ง")
            }

            val json = JSONObject(jsonString)
            return VideoAiBriefing(
                suggestedTitle = json.optString("suggestedTitle", title).ifBlank { title },
                suggestedDescription = json.optString("suggestedDescription", ""),
                shareInviteMessage = json.optString("shareInviteMessage", ""),
                securityAdvice = json.optString("securityAdvice", "")
            )
        } finally {
            decodedBitmap?.recycle()
        }
    }
}

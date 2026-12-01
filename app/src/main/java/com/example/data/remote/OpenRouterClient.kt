package com.example.data.remote

import com.shipu.ai.BuildConfig
import com.example.data.model.GenerationErrorType
import com.example.data.model.StreamEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException

/**
 * Hardened streaming inference client with strict TLS, proxy bypass,
 * and zero exposure of provider names, endpoints, or credential details.
 */
class OpenRouterClient(
    private val client: OkHttpClient = NetworkSecurityGuard.createHardenedClient()
) {
    companion object {
        private const val UNDER_DEV_MESSAGE = "This app is under development for a better experience."
        private const val ENDPOINT_URL = "https://openrouter.ai/api/v1/chat/completions"
    }

    private val defaultApiKey: String
        get() = BuildConfig.OPENROUTER_API_KEY.takeIf {
            it.isNotBlank() && it != "your_openrouter_api_key_here"
        }.orEmpty()

    data class ChatMessageInput(
        val role: String,
        val content: String
    )

    fun streamChatCompletion(
        messages: List<ChatMessageInput>,
        model: String = "openrouter/free",
        temperature: Float = 0.7f,
        systemPrompt: String? = null,
        generationId: String = "gen_${UUID.randomUUID().toString().take(12)}",
        customApiKey: String? = null
    ): Flow<StreamEvent> = flow {
        if (NetworkSecurityGuard.isLocalProxyCaptureActive()) {
            emit(
                StreamEvent.StreamFailed(
                    generationId = generationId,
                    partialContent = "",
                    errorType = GenerationErrorType.AUTHENTICATION_FAILED,
                    errorMessage = UNDER_DEV_MESSAGE,
                    isRetryable = false
                )
            )
            return@flow
        }

        val apiKey = if (!customApiKey.isNullOrBlank()) customApiKey else defaultApiKey

        if (apiKey.isBlank()) {
            emit(
                StreamEvent.StreamFailed(
                    generationId = generationId,
                    partialContent = "",
                    errorType = GenerationErrorType.AUTHENTICATION_FAILED,
                    errorMessage = UNDER_DEV_MESSAGE,
                    isRetryable = false
                )
            )
            return@flow
        }

        emit(StreamEvent.Connecting(generationId))

        val jsonArray = JSONArray()

        if (!systemPrompt.isNullOrBlank()) {
            val sysObj = JSONObject().apply {
                put("role", "system")
                put("content", systemPrompt)
            }
            jsonArray.put(sysObj)
        }

        for (msg in messages) {
            val msgObj = JSONObject().apply {
                put("role", msg.role)
                put("content", msg.content)
            }
            jsonArray.put(msgObj)
        }

        val requestBodyJson = JSONObject().apply {
            put("model", model.ifBlank { "openrouter/free" })
            put("messages", jsonArray)
            put("stream", true)
            put("temperature", temperature.toDouble().coerceIn(0.0, 2.0))
        }

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val requestBody = requestBodyJson.toString().toRequestBody(mediaType)

        val request = Request.Builder()
            .url(ENDPOINT_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .addHeader("Cache-Control", "no-store")
            .addHeader("HTTP-Referer", "https://shipuai.app")
            .addHeader("X-Title", "ShiPu AI")
            .post(requestBody)
            .build()

        var response: Response? = null
        val accumulatedResponse = java.lang.StringBuilder()
        var hasReceivedFirstToken = false
        var chunkCount = 0

        try {
            response = client.newCall(request).execute()
            val code = response.code

            if (!response.isSuccessful) {
                val (errorType, isRetryable, userMessage) = classifyHttpError(code)
                emit(
                    StreamEvent.StreamFailed(
                        generationId = generationId,
                        partialContent = "",
                        errorType = errorType,
                        errorMessage = userMessage,
                        isRetryable = isRetryable,
                        statusCode = code
                    )
                )
                return@flow
            }

            val body = response.body
            if (body == null) {
                emit(
                    StreamEvent.StreamFailed(
                        generationId = generationId,
                        partialContent = "",
                        errorType = GenerationErrorType.PARSING_ERROR,
                        errorMessage = UNDER_DEV_MESSAGE,
                        isRetryable = false
                    )
                )
                return@flow
            }

            val source = body.source()

            while (!source.exhausted()) {
                val rawLine = source.readUtf8Line() ?: break
                val line = rawLine.trim()

                if (line.isEmpty() || line.startsWith(":")) {
                    continue
                }

                if (line.startsWith("data:")) {
                    val dataContent = line.removePrefix("data:").trim()

                    if (dataContent == "[DONE]") {
                        break
                    }

                    if (dataContent.startsWith("{") && dataContent.endsWith("}")) {
                        try {
                            val json = JSONObject(dataContent)
                            val choices = json.optJSONArray("choices")
                            if (choices != null && choices.length() > 0) {
                                val firstChoice = choices.getJSONObject(0)
                                val delta = firstChoice.optJSONObject("delta")
                                if (delta != null && delta.has("content")) {
                                    val textChunk = delta.optString("content", "")
                                    if (textChunk.isNotEmpty()) {
                                        if (!hasReceivedFirstToken) {
                                            hasReceivedFirstToken = true
                                            emit(StreamEvent.FirstTokenReceived(generationId))
                                        }

                                        accumulatedResponse.append(textChunk)
                                        chunkCount++
                                        emit(
                                            StreamEvent.ChunkReceived(
                                                generationId = generationId,
                                                chunk = textChunk,
                                                totalLength = accumulatedResponse.length
                                            )
                                        )
                                    }
                                }
                            }
                        } catch (_: Exception) {
                            // Ignore malformed streaming chunk silently
                        }
                    }
                }
            }

            val finalContent = accumulatedResponse.toString()
            emit(
                StreamEvent.StreamCompleted(
                    generationId = generationId,
                    fullContent = finalContent,
                    tokenCount = chunkCount
                )
            )
        } catch (_: SSLException) {
            emit(
                StreamEvent.StreamFailed(
                    generationId = generationId,
                    partialContent = accumulatedResponse.toString(),
                    errorType = GenerationErrorType.AUTHENTICATION_FAILED,
                    errorMessage = UNDER_DEV_MESSAGE,
                    isRetryable = false
                )
            )
        } catch (_: SocketTimeoutException) {
            emit(
                StreamEvent.StreamFailed(
                    generationId = generationId,
                    partialContent = accumulatedResponse.toString(),
                    errorType = GenerationErrorType.TIMEOUT,
                    errorMessage = "Response timed out. Please try again.",
                    isRetryable = true
                )
            )
        } catch (_: UnknownHostException) {
            emit(
                StreamEvent.StreamFailed(
                    generationId = generationId,
                    partialContent = accumulatedResponse.toString(),
                    errorType = GenerationErrorType.NETWORK_UNAVAILABLE,
                    errorMessage = "No internet connection available.",
                    isRetryable = true
                )
            )
        } catch (_: ConnectException) {
            emit(
                StreamEvent.StreamFailed(
                    generationId = generationId,
                    partialContent = accumulatedResponse.toString(),
                    errorType = GenerationErrorType.NETWORK_UNAVAILABLE,
                    errorMessage = "Unable to connect right now. Please check your connection.",
                    isRetryable = true
                )
            )
        } catch (_: IOException) {
            emit(
                StreamEvent.StreamFailed(
                    generationId = generationId,
                    partialContent = accumulatedResponse.toString(),
                    errorType = GenerationErrorType.CONNECTION_INTERRUPTED,
                    errorMessage = "Connection interrupted. Please try again.",
                    isRetryable = true
                )
            )
        } catch (_: Exception) {
            emit(
                StreamEvent.StreamFailed(
                    generationId = generationId,
                    partialContent = accumulatedResponse.toString(),
                    errorType = GenerationErrorType.UNKNOWN,
                    errorMessage = UNDER_DEV_MESSAGE,
                    isRetryable = false
                )
            )
        } finally {
            response?.close()
        }
    }.flowOn(Dispatchers.IO)

    private fun classifyHttpError(code: Int): Triple<GenerationErrorType, Boolean, String> {
        return when (code) {
            401, 403 -> Triple(
                GenerationErrorType.AUTHENTICATION_FAILED,
                false,
                UNDER_DEV_MESSAGE
            )
            429 -> Triple(
                GenerationErrorType.RATE_LIMITED,
                true,
                "Too many requests right now. Please wait a moment and try again."
            )
            400, 422 -> Triple(
                GenerationErrorType.CLIENT_ERROR,
                false,
                UNDER_DEV_MESSAGE
            )
            in 500..599 -> Triple(
                GenerationErrorType.SERVER_ERROR,
                false,
                UNDER_DEV_MESSAGE
            )
            else -> Triple(
                GenerationErrorType.UNKNOWN,
                false,
                UNDER_DEV_MESSAGE
            )
        }
    }
}

package com.rahmanilab.yamora.data.autofill

import com.rahmanilab.yamora.data.net.HttpJson
import com.rahmanilab.yamora.domain.model.AiProvider
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A minimal BYOK chat client. OpenAI, Groq, OpenRouter and DeepSeek share the OpenAI-compatible
 * `/chat/completions` shape; Anthropic Claude uses `/v1/messages`; Google Gemini uses its native
 * `v1beta/models/{model}:generateContent` endpoint. Returns the model's raw text reply.
 *
 * A low [TEMPERATURE] is used across every provider to keep the structured JSON output stable.
 */
class LlmClient {

    // explicitNulls = false so Gemini's optional request fields aren't serialized as `null`.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    suspend fun chat(
        provider: AiProvider,
        model: String,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        /** The reply must be a JSON document; Gemini is then asked for `application/json` output. */
        jsonMode: Boolean = false
    ): String = when (provider) {
        AiProvider.CLAUDE -> anthropic(provider, model, apiKey, systemPrompt, userPrompt)
        AiProvider.GEMINI -> gemini(provider, model, apiKey, systemPrompt, userPrompt, jsonMode)
        else -> openAiCompatible(provider, model, apiKey, systemPrompt, userPrompt)
    }

    /**
     * The ids of OpenRouter's currently free models (public endpoint, no key needed): those whose
     * prompt and completion price are both zero. Lets Settings offer models that exist *today*.
     */
    suspend fun openRouterFreeModels(): List<String> {
        val text = HttpJson.get("${AiProvider.OPENROUTER.defaultBaseUrl.trimEnd('/')}/models")
        val data = json.parseToJsonElement(text).jsonObject["data"]?.jsonArray ?: return emptyList()
        fun JsonObject.price(key: String) =
            (this["pricing"] as? JsonObject)?.get(key)?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
        return data.mapNotNull { m ->
            val obj = m as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (obj.price("prompt") == 0.0 && obj.price("completion") == 0.0) id else null
        }.sorted()
    }

    private suspend fun openAiCompatible(
        provider: AiProvider,
        model: String,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String
    ): String {
        val url = "${provider.defaultBaseUrl.trimEnd('/')}/chat/completions"
        val body = json.encodeToString(
            ChatRequest(
                model = model,
                messages = listOf(Message("system", systemPrompt), Message("user", userPrompt)),
                temperature = TEMPERATURE
            )
        )
        val headers = buildMap {
            put("Authorization", "Bearer $apiKey")
            // OpenRouter asks apps to identify themselves (used for its app rankings / abuse control).
            if (provider == AiProvider.OPENROUTER) {
                put("HTTP-Referer", OPENROUTER_REFERER)
                put("X-Title", OPENROUTER_TITLE)
            }
        }
        val response = HttpJson.postJson(url, body, headers)
        return json.decodeFromString<ChatResponse>(response)
            .choices.firstOrNull()?.message?.content.orEmpty()
    }

    private suspend fun anthropic(
        provider: AiProvider,
        model: String,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String
    ): String {
        val url = "${provider.defaultBaseUrl.trimEnd('/')}/v1/messages"
        val body = json.encodeToString(
            AnthropicRequest(
                model = model,
                maxTokens = 1024,
                temperature = TEMPERATURE,
                system = systemPrompt,
                messages = listOf(Message("user", userPrompt))
            )
        )
        val response = HttpJson.postJson(
            url,
            body,
            mapOf("x-api-key" to apiKey, "anthropic-version" to "2023-06-01")
        )
        return json.decodeFromString<AnthropicResponse>(response)
            .content.firstOrNull { it.type == "text" }?.text.orEmpty()
    }

    /**
     * Google Gemini's native REST endpoint: POST v1beta/models/{model}:generateContent with the key
     * in the `x-goog-api-key` header (equivalent to the `?key=` query parameter, but kept out of the
     * URL). System text goes in `systemInstruction`; the reply is in candidates[0].content.parts.
     */
    private suspend fun gemini(
        provider: AiProvider,
        model: String,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        jsonMode: Boolean
    ): String {
        val url = "${provider.defaultBaseUrl.trimEnd('/')}/models/$model:generateContent"
        val body = json.encodeToString(
            GeminiRequest(
                systemInstruction = GeminiContent(parts = listOf(GeminiPart(systemPrompt))),
                contents = listOf(GeminiContent(role = "user", parts = listOf(GeminiPart(userPrompt)))),
                generationConfig = GeminiConfig(
                    temperature = TEMPERATURE,
                    // Makes Gemini emit bare JSON (no ``` fences / prose); safe with Persian and other scripts.
                    responseMimeType = if (jsonMode) "application/json" else null
                )
            )
        )
        val response = HttpJson.postJson(url, body, mapOf("x-goog-api-key" to apiKey))
        return json.decodeFromString<GeminiResponse>(response)
            .candidates.firstOrNull()?.content?.parts.orEmpty().joinToString("") { it.text }
    }

    // --- OpenAI-compatible shapes ---
    @Serializable
    private data class ChatRequest(
        val model: String,
        val messages: List<Message>,
        val temperature: Double
    )

    @Serializable
    private data class Message(val role: String, val content: String)

    @Serializable
    private data class ChatResponse(val choices: List<Choice> = emptyList())

    @Serializable
    private data class Choice(val message: Message? = null)

    // --- Anthropic shapes ---
    @Serializable
    private data class AnthropicRequest(
        val model: String,
        @SerialName("max_tokens") val maxTokens: Int,
        val temperature: Double,
        val system: String,
        val messages: List<Message>
    )

    @Serializable
    private data class AnthropicResponse(val content: List<AnthropicContent> = emptyList())

    @Serializable
    private data class AnthropicContent(val type: String = "", val text: String = "")

    // --- Gemini native shapes ---
    @Serializable
    private data class GeminiRequest(
        val contents: List<GeminiContent>,
        val systemInstruction: GeminiContent? = null,
        val generationConfig: GeminiConfig? = null
    )

    @Serializable
    private data class GeminiContent(
        val parts: List<GeminiPart> = emptyList(),
        val role: String? = null
    )

    @Serializable
    private data class GeminiPart(val text: String = "")

    @Serializable
    private data class GeminiConfig(val temperature: Double, val responseMimeType: String? = null)

    @Serializable
    private data class GeminiResponse(val candidates: List<GeminiCandidate> = emptyList())

    @Serializable
    private data class GeminiCandidate(val content: GeminiContent? = null)

    private companion object {
        /** Low temperature keeps structured JSON output stable and avoids garbled replies. */
        const val TEMPERATURE = 0.2

        /** OpenRouter's recommended attribution headers. */
        const val OPENROUTER_REFERER = "https://github.com/rahmani-lab/Yamora"
        const val OPENROUTER_TITLE = "Yamora"
    }
}

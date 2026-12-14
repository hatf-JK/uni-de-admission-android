package com.example.llm

import com.example.data.DiscoveredModelInfo
import com.example.data.ProviderSpec
import com.example.data.TokenStats
import com.example.data.TuningConfig
import com.example.security.KeyVault
import com.example.security.SecretRedactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class CanonicalMessage(val role: String, val content: String)

data class CanonicalStreamChunk(
    val deltaText: String = "",
    val usage: TokenStats? = null,
    val finishReason: String? = null,
)

data class ModelDiscoveryResult(
    val ok: Boolean,
    val source: String, // "live_api_key" | "starter_defaults"
    val modelInfos: List<DiscoveredModelInfo>,
    val latencyMs: Long,
    val message: String,
)

class LlmProviderException(
    val code: String,
    val userMessage: String,
) : Exception(userMessage)

/** Simple thread-safe Circuit Breaker protecting against cascading hangs on failing upstream APIs. */
class CircuitBreaker(
    private val failureThreshold: Int = 4,
    private val recoveryMs: Long = 30_000L,
) {
    private var failures = 0
    private var openedAtMs = 0L

    @Synchronized
    fun allowRequest(): Boolean {
        if (failures < failureThreshold) return true
        if (System.currentTimeMillis() - openedAtMs >= recoveryMs) return true
        return false
    }

    @Synchronized
    fun remainingCooldownSec(): Int {
        val elapsed = System.currentTimeMillis() - openedAtMs
        return (((recoveryMs - elapsed).coerceAtLeast(0L)) / 1000L).toInt() + 1
    }

    @Synchronized
    fun recordSuccess() {
        failures = 0
        openedAtMs = 0L
    }

    @Synchronized
    fun recordFailure() {
        failures++
        if (failures >= failureThreshold) openedAtMs = System.currentTimeMillis()
    }

    @Synchronized
    fun stateLabel(): String = when {
        failures < failureThreshold -> "CLOSED"
        System.currentTimeMillis() - openedAtMs >= recoveryMs -> "HALF-OPEN"
        else -> "OPEN"
    }
}

/**
 * Segregated multi-provider LLM gateway strictly adhering to `platform_profile.yaml`:
 * - Google Gemini native REST SSE dialect (`gemini-helium` primary default, thinking-token headroom)
 * - OpenAI, Groq, OpenRouter, Custom OpenAI-Compatible HTTPS endpoints
 * - Anthropic Claude native Messages API dialect
 * - Desktop-only Local Ollama omitted on Android (`enable_local_ollama_daemon: false`)
 */
class LlmGateway(private val keyVault: KeyVault) {

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val breakers = ConcurrentHashMap<String, CircuitBreaker>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    companion object {
        val PROVIDER_SPECS: List<ProviderSpec> = listOf(
            ProviderSpec(
                providerId = "gemini",
                displayName = "Google Gemini (Primary Default)",
                shortName = "Google Gemini",
                dialectFamily = "google-genai native",
                badgeNote = "Primary dialect: x-goog-api-key, system_instruction, thinking-token headroom & live model catalog",
                keyUrl = "https://aistudio.google.com/apikey",
                defaultBaseUrl = null,
                keyRequired = true,
                allowedKeyTypes = listOf("standard", "project_scoped", "vertex_express"),
                expectedPrefixes = listOf("AIza", "AQ."),
                recommendedModels = listOf(
                    "gemini-helium",
                    "gemini-4-helium",
                    "gemini-4-hydrogen",
                    "gemini-4-neon",
                    "gemini-4-carbon",
                    "gemini-3.8-flash",
                    "gemma-4-31b-it",
                ),
            ),
            ProviderSpec(
                providerId = "openai",
                displayName = "OpenAI",
                shortName = "OpenAI",
                dialectFamily = "openai-v1",
                badgeNote = "Bearer sk-..., GPT-6 family (auto-maps max_completion_tokens)",
                keyUrl = "https://platform.openai.com/api-keys",
                defaultBaseUrl = "https://api.openai.com/v1",
                keyRequired = true,
                allowedKeyTypes = listOf("standard", "project_scoped", "org_scoped"),
                expectedPrefixes = listOf("sk-"),
                recommendedModels = listOf("gpt-6-luna", "gpt-6.2-sol", "gpt-6.1-terra", "gpt-6.3-astra"),
            ),
            ProviderSpec(
                providerId = "groq",
                displayName = "Groq (Ultra-Fast LPU)",
                shortName = "Groq LPU",
                dialectFamily = "groq-lpu",
                badgeNote = "Bearer gsk_..., active GPT-OSS & Qwen 3.8 LPU models",
                keyUrl = "https://console.groq.com/keys",
                defaultBaseUrl = "https://api.groq.com/openai/v1",
                keyRequired = true,
                allowedKeyTypes = listOf("standard", "project_scoped"),
                expectedPrefixes = listOf("gsk_"),
                recommendedModels = listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b", "qwen/qwen3.8-27b", "openai/gpt-oss-safeguard-20b"),
            ),
            ProviderSpec(
                providerId = "openrouter",
                displayName = "OpenRouter (Multi-Model Gateway)",
                shortName = "OpenRouter",
                dialectFamily = "openrouter-v1",
                badgeNote = "Bearer sk-or-..., routes across Gemini Helium / Claude 5.5 / GPT-6",
                keyUrl = "https://openrouter.ai/keys",
                defaultBaseUrl = "https://openrouter.ai/api/v1",
                keyRequired = true,
                allowedKeyTypes = listOf("router_gateway", "standard"),
                expectedPrefixes = listOf("sk-or-"),
                recommendedModels = listOf(
                    "google/gemini-helium",
                    "google/gemini-4-hydrogen",
                    "anthropic/claude-sonnet-5-5",
                    "openai/gpt-6-luna",
                    "openai/gpt-6.2-sol",
                ),
            ),
            ProviderSpec(
                providerId = "anthropic",
                displayName = "Anthropic Claude",
                shortName = "Anthropic",
                dialectFamily = "anthropic-messages",
                badgeNote = "x-api-key + anthropic-version, dateless Claude 5.5/5.2 IDs, top-level system block",
                keyUrl = "https://console.anthropic.com/settings/keys",
                defaultBaseUrl = "https://api.anthropic.com/v1",
                keyRequired = true,
                allowedKeyTypes = listOf("standard", "project_scoped"),
                expectedPrefixes = listOf("sk-ant-"),
                recommendedModels = listOf("claude-sonnet-5-5", "claude-haiku-5-5", "claude-opus-5-5", "claude-fable-5-2"),
            ),
            ProviderSpec(
                providerId = "openai_compatible",
                displayName = "Custom OpenAI-Compatible HTTPS",
                shortName = "Custom HTTPS",
                dialectFamily = "openai-compat",
                badgeNote = "For DeepSeek, Mistral, Together, or self-hosted HTTPS TLS 1.3 gateways",
                keyUrl = "https://platform.openai.com/docs/api-reference",
                defaultBaseUrl = "https://api.deepseek.com/v1",
                keyRequired = false,
                allowedKeyTypes = listOf("router_gateway", "standard", "local_keyless"),
                expectedPrefixes = emptyList(),
                recommendedModels = listOf("deepseek-chat", "mistral-large-latest"),
            ),
        )

        val DEPRECATED_MODELS: Map<String, Pair<String, String>> = mapOf(
            "gemini-2.5-flash" to ("gemini-helium" to "Retired/auto-routed by Google. Use gemini-helium instead."),
            "gemini-2.5-pro" to ("gemini-4-carbon" to "Retired/auto-routed by Google. Use gemini-4-carbon or gemini-helium."),
            "gemini-2.5-flash-lite" to ("gemini-helium" to "Legacy Gemini 2.5 tier. Use gemini-helium instead."),
            "gemini-2.0-flash" to ("gemini-helium" to "Retired Gemini 2.0 model. Use gemini-helium instead."),
            "gemini-3.5-flash" to ("gemini-helium" to "Approaching obsolescence; use gemini-helium."),
            "gemini-hydrogen" to ("gemini-4-hydrogen" to "Invalid short alias — exact API ID is 'gemini-4-hydrogen'."),
            "gemini-3.1-preview" to ("gemini-3.1-pro-preview" to "Invalid short alias — exact API ID is 'gemini-3.1-pro-preview'."),
            "gemini-4-argon" to ("gemini-4-carbon" to "Deprecated and auto-routed to gemini-4-carbon."),
            "gpt-4.1-mini" to ("gpt-6-luna" to "Retired OpenAI GPT-4.1 tier. Use gpt-6-luna."),
            "gpt-4.1" to ("gpt-6.2-sol" to "Retired OpenAI GPT-4.1 tier. Use gpt-6.2-sol."),
            "gpt-4o-mini" to ("gpt-6-luna" to "Retired OpenAI GPT-4o tier. Use gpt-6-luna."),
            "o4-mini" to ("gpt-6.2-sol" to "Legacy OpenAI o4 tier. Use gpt-6.2-sol."),
            "llama-3.3-70b-versatile" to ("openai/gpt-oss-120b" to "Shut down on Groq public tiers. Use openai/gpt-oss-120b."),
            "llama-3.1-8b-instant" to ("openai/gpt-oss-20b" to "Shut down on Groq public tiers. Use openai/gpt-oss-20b."),
            "claude-sonnet-4-20250514" to ("claude-sonnet-5-5" to "Retired legacy dated Claude 4 ID. Use claude-sonnet-5-5."),
            "claude-3-5-haiku-20241022" to ("claude-haiku-5-5" to "Retired legacy dated Claude 3.5 ID. Use claude-haiku-5-5."),
        )

        private val GEMINI_NON_CHAT_TOKENS = listOf(
            "embedding", "-tts", "-image", "nano-banana", "lyria",
            "transcribe", "robotics", "computer-use", "aqa", "imagen", "veo", "deep-research",
        )

        private val GEMINI_PRIORITY = listOf(
            "gemini-helium", "gemini-4-helium", "gemini-4-hydrogen", "gemini-4-neon",
            "gemini-4-carbon", "gemini-3.8-flash", "gemini-3.7-flash", "gemini-3.6-flash",
            "gemini-3.5-flash-lite", "gemini-3.1-pro-preview", "gemini-flash-latest",
            "gemini-pro-latest", "gemma-4-31b-it", "gemma-4-26b-a4b-it",
        )

        fun specFor(providerId: String): ProviderSpec =
            PROVIDER_SPECS.firstOrNull { it.providerId == providerId } ?: PROVIDER_SPECS.first()

        fun checkDeprecation(modelId: String): Pair<String, String>? =
            DEPRECATED_MODELS[modelId.trim().lowercase()]

        fun starterModelInfos(providerId: String): List<DiscoveredModelInfo> =
            specFor(providerId).recommendedModels.mapIndexed { idx, id ->
                DiscoveredModelInfo(
                    id = id,
                    displayName = id,
                    isRecommended = idx == 0,
                    isDeprecated = false,
                    note = "Generally available starter / free-tier model",
                )
            }
    }

    fun getCircuitState(providerId: String): String =
        breakers.getOrPut(providerId) { CircuitBreaker() }.stateLabel()

    fun isProviderConfigured(providerId: String): Boolean {
        val spec = specFor(providerId)
        val cred = keyVault.getCredential(providerId) ?: return false
        return if (spec.keyRequired) cred.apiKey.isNotBlank() else !cred.baseUrl.isNullOrBlank()
    }

    suspend fun discoverModels(
        providerId: String,
        apiKeyOverride: String? = null,
        baseUrlOverride: String? = null,
    ): ModelDiscoveryResult = withContext(Dispatchers.IO) {
        val pid = providerId.lowercase().trim()
        val spec = specFor(pid)
        val stored = keyVault.getCredential(pid)
        val apiKey = apiKeyOverride?.trim()?.ifEmpty { null } ?: stored?.apiKey.orEmpty()
        val baseUrl = (baseUrlOverride?.trim()?.ifEmpty { null } ?: stored?.baseUrl ?: spec.defaultBaseUrl)?.trimEnd('/')

        if (spec.keyRequired && apiKey.isEmpty()) {
            return@withContext ModelDiscoveryResult(
                ok = false,
                source = "starter_defaults",
                modelInfos = starterModelInfos(pid),
                latencyMs = 0L,
                message = "No API key saved yet — showing starter defaults for ${spec.shortName}.",
            )
        }

        val start = System.currentTimeMillis()
        try {
            val models = when (pid) {
                "gemini" -> fetchGeminiModels(apiKey)
                "anthropic" -> fetchAnthropicModels(apiKey, baseUrl ?: "https://api.anthropic.com/v1")
                else -> {
                    val url = baseUrl ?: throw LlmProviderException("${pid.uppercase()}_URL_MISSING", "Enter an HTTPS Base URL first.")
                    if (!url.startsWith("https://")) throw LlmProviderException("HTTPS_REQUIRED", "Endpoint Base URL must use secure https://.")
                    fetchOpenAiCompatModels(pid, apiKey, url)
                }
            }
            val elapsed = System.currentTimeMillis() - start
            if (models.isEmpty()) {
                return@withContext ModelDiscoveryResult(
                    ok = false,
                    source = "starter_defaults",
                    modelInfos = starterModelInfos(pid),
                    latencyMs = elapsed,
                    message = "Provider responded but returned 0 chat models — showing starter defaults.",
                )
            }
            ModelDiscoveryResult(
                ok = true,
                source = "live_api_key",
                modelInfos = models,
                latencyMs = elapsed,
                message = "Verified ${spec.shortName} & loaded ${models.size} exact key-qualified model(s).",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            val safeMsg = SecretRedactor.redact(e.message ?: "Request failed").take(180)
            ModelDiscoveryResult(
                ok = false,
                source = "starter_defaults",
                modelInfos = starterModelInfos(pid),
                latencyMs = elapsed,
                message = safeMsg,
            )
        }
    }

    private fun fetchGeminiModels(apiKey: String): List<DiscoveredModelInfo> {
        val all = mutableListOf<DiscoveredModelInfo>()
        var pageToken: String? = null
        var pages = 0
        do {
            val url = buildString {
                append("https://generativelanguage.googleapis.com/v1beta/models?pageSize=100")
                if (!pageToken.isNullOrEmpty()) {
                    append("&pageToken=").append(URLEncoder.encode(pageToken, Charsets.UTF_8.name()))
                }
            }
            val req = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val safeBody = SecretRedactor.redact(body).take(120)
                    throw LlmProviderException("GEMINI_HTTP_${resp.code}", "Gemini API returned HTTP ${resp.code}: $safeBody")
                }
                val root = try {
                    json.parseToJsonElement(body).jsonObject
                } catch (_: Exception) {
                    throw LlmProviderException("GEMINI_INVALID_JSON", "Gemini returned malformed JSON while listing models.")
                }
                root["models"]?.jsonArray?.forEach { el ->
                    val m = el.jsonObject
                    val rawName = m["name"]?.jsonPrimitive?.content ?: return@forEach
                    val id = rawName.removePrefix("models/")
                    val idLow = id.lowercase()
                    val methods = m["supportedGenerationMethods"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
                    if ("generateContent" !in methods) return@forEach
                    if (GEMINI_NON_CHAT_TOKENS.any { it in idLow }) return@forEach
                    val dep = checkDeprecation(id)
                    all += DiscoveredModelInfo(
                        id = id,
                        displayName = m["displayName"]?.jsonPrimitive?.content ?: id,
                        isRecommended = id in GEMINI_PRIORITY.take(5),
                        isDeprecated = dep != null,
                        note = dep?.second ?: (m["description"]?.jsonPrimitive?.content?.take(80) ?: ""),
                        contextWindow = m["inputTokenLimit"]?.jsonPrimitive?.intOrNull,
                        outputLimit = m["outputTokenLimit"]?.jsonPrimitive?.intOrNull,
                    )
                }
                pageToken = root["nextPageToken"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            }
            pages++
        } while (pageToken != null && pages < 6)

        return all.distinctBy { it.id }.sortedWith(
            compareBy<DiscoveredModelInfo>(
                { if (it.isDeprecated) 2 else if (it.id in GEMINI_PRIORITY || it.id.startsWith("gemini-4") || it.id.startsWith("gemini-helium")) 0 else 1 },
                { val idx = GEMINI_PRIORITY.indexOf(it.id); if (idx >= 0) idx else 500 },
                { it.id },
            )
        )
    }

    private fun fetchAnthropicModels(apiKey: String, baseUrl: String): List<DiscoveredModelInfo> {
        val req = Request.Builder()
            .url("$baseUrl/models")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw LlmProviderException("ANTHROPIC_HTTP_${resp.code}", "Anthropic returned HTTP ${resp.code}.")
            }
            val root = try {
                json.parseToJsonElement(body).jsonObject
            } catch (_: Exception) {
                throw LlmProviderException("ANTHROPIC_INVALID_JSON", "Anthropic returned malformed JSON while listing models.")
            }
            return root["data"]?.jsonArray?.mapNotNull { el ->
                val o = el.jsonObject
                val id = o["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val dep = checkDeprecation(id)
                DiscoveredModelInfo(
                    id = id,
                    displayName = o["display_name"]?.jsonPrimitive?.content ?: id,
                    isRecommended = id.contains("sonnet-5-5") || id.contains("haiku-5-5"),
                    isDeprecated = dep != null,
                    note = dep?.second.orEmpty(),
                )
            }?.sortedBy { if (it.isDeprecated) "z_${it.id}" else "a_${it.id}" }.orEmpty()
        }
    }

    private fun fetchOpenAiCompatModels(pid: String, apiKey: String, baseUrl: String): List<DiscoveredModelInfo> {
        val builder = Request.Builder().url("$baseUrl/models").get()
        if (apiKey.isNotEmpty()) builder.header("Authorization", "Bearer $apiKey")
        client.newCall(builder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw LlmProviderException("${pid.uppercase()}_HTTP_${resp.code}", "${specFor(pid).shortName} returned HTTP ${resp.code}.")
            }
            val root = try {
                json.parseToJsonElement(body).jsonObject
            } catch (_: Exception) {
                throw LlmProviderException("${pid.uppercase()}_INVALID_JSON", "${specFor(pid).shortName} returned malformed JSON while listing models.")
            }
            val arr = root["data"]?.jsonArray ?: JsonArray(emptyList())
            val skipTokens = listOf("embed", "whisper", "tts", "dall-e", "moderation", "audio")
            return arr.mapNotNull { el ->
                val o = el.jsonObject
                val id = o["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val low = id.lowercase()
                if (skipTokens.any { it in low }) return@mapNotNull null
                val dep = checkDeprecation(id)
                DiscoveredModelInfo(
                    id = id,
                    displayName = o["name"]?.jsonPrimitive?.content ?: id,
                    isRecommended = id in specFor(pid).recommendedModels,
                    isDeprecated = dep != null,
                    note = dep?.second.orEmpty(),
                    contextWindow = o["context_length"]?.jsonPrimitive?.intOrNull,
                )
            }.distinctBy { it.id }.sortedWith(
                compareBy<DiscoveredModelInfo>(
                    { if (it.isDeprecated) 2 else if (it.isRecommended) 0 else 1 },
                    { it.id },
                )
            )
        }
    }

    fun streamChat(
        providerId: String,
        modelId: String,
        systemPrompt: String,
        messages: List<CanonicalMessage>,
        tuning: TuningConfig,
    ): Flow<CanonicalStreamChunk> = flow {
        val pid = providerId.lowercase().trim()
        val spec = specFor(pid)
        val breaker = breakers.getOrPut(pid) { CircuitBreaker() }
        if (!breaker.allowRequest()) {
            throw LlmProviderException(
                "PROVIDER_CIRCUIT_OPEN",
                "$pid experienced repeated errors and is paused briefly (${breaker.remainingCooldownSec()}s cooldown). Try again shortly or switch provider in Menu (☰).",
            )
        }

        val cred = keyVault.getCredential(pid)
        val apiKey = cred?.apiKey.orEmpty()
        val baseUrl = (cred?.baseUrl ?: spec.defaultBaseUrl)?.trimEnd('/')

        if (spec.keyRequired && apiKey.isEmpty()) {
            val code = if (pid == "gemini") "GEMINI_KEY_MISSING" else "${pid.uppercase()}_KEY_MISSING"
            throw LlmProviderException(
                code,
                "Please enter your ${spec.shortName} API key in Menu (☰) → API Keys & RAG Tuning.",
            )
        }

        try {
            when (pid) {
                "gemini" -> streamGemini(apiKey, modelId, systemPrompt, messages, tuning, withThinking = true)
                    .collect { emit(it) }
                "anthropic" -> streamAnthropic(apiKey, baseUrl ?: "https://api.anthropic.com/v1", modelId, systemPrompt, messages, tuning)
                    .collect { emit(it) }
                else -> {
                    val url = baseUrl ?: throw LlmProviderException("${pid.uppercase()}_URL_MISSING", "Configure HTTPS Base URL in API Keys & RAG Tuning.")
                    if (!url.startsWith("https://")) throw LlmProviderException("HTTPS_REQUIRED", "Only secure HTTPS endpoints are permitted.")
                    streamOpenAiFamily(pid, apiKey, url, modelId, systemPrompt, messages, tuning)
                        .collect { emit(it) }
                }
            }
            breaker.recordSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: LlmProviderException) {
            if (!e.code.endsWith("KEY_MISSING")) breaker.recordFailure()
            throw e
        } catch (e: Exception) {
            // If coroutine was cancelled while OkHttp socket read aborted, rethrow CancellationException
            // without tripping the circuit breaker.
            currentCoroutineContext().ensureActive()
            breaker.recordFailure()
            throw LlmProviderException(
                "${pid.uppercase()}_ERROR",
                SecretRedactor.redact(e.message ?: "Network error while contacting ${spec.shortName}").take(220),
            )
        }
    }.flowOn(Dispatchers.IO)

    private fun streamGemini(
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        messages: List<CanonicalMessage>,
        tuning: TuningConfig,
        withThinking: Boolean,
    ): Flow<CanonicalStreamChunk> = flow {
        val modelLow = modelId.lowercase()
        val supportsThinking = (modelLow.startsWith("gemini-helium") || modelLow.startsWith("gemini-4") || modelLow.startsWith("gemini-3")) &&
            "image" !in modelLow && "tts" !in modelLow
        // Guarantee thinking-token headroom so internal thoughts NEVER starve visible Markdown tables!
        val effectiveMaxTokens = if (supportsThinking) maxOf(tuning.maxOutputTokens, 8192) else tuning.maxOutputTokens

        val payload = buildJsonObject {
            put("system_instruction", buildJsonObject {
                put("parts", buildJsonArray { add(buildJsonObject { put("text", systemPrompt) }) })
            })
            put("contents", buildJsonArray {
                for (m in messages) {
                    add(buildJsonObject {
                        put("role", if (m.role == "assistant") "model" else "user")
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", m.content) }) })
                    })
                }
            })
            put("generationConfig", buildJsonObject {
                put("temperature", tuning.temperature)
                put("topP", tuning.topP)
                put("maxOutputTokens", effectiveMaxTokens)
                if (supportsThinking && withThinking) {
                    put("thinkingConfig", buildJsonObject { put("thinkingLevel", "LOW") })
                }
            })
        }

        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$modelId:streamGenerateContent?alt=sse")
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        var emittedChars = 0
        var lastUsage: TokenStats? = null
        var retryWithoutThinking = false

        val call = client.newCall(req)
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) call.cancel()
        }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = SecretRedactor.redact(resp.body?.string().orEmpty())
                    if (resp.code == 400 && withThinking && supportsThinking && errBody.contains("thinking", ignoreCase = true)) {
                        retryWithoutThinking = true
                    } else {
                        val dep = checkDeprecation(modelId)
                        val code = when (resp.code) {
                            401, 403 -> "GEMINI_AUTH_ERROR"
                            404 -> "GEMINI_MODEL_NOT_FOUND"
                            429 -> "GEMINI_RATE_LIMIT"
                            else -> "GEMINI_HTTP_${resp.code}"
                        }
                        val hint = if (resp.code == 404 && dep != null) " Did you mean '${dep.first}'?" else ""
                        val msg = when (resp.code) {
                            401, 403 -> "Your Google Gemini API key appears invalid or lacks permission."
                            404 -> "Gemini model '$modelId' was rejected or not found for this API key.$hint"
                            429 -> "Google Gemini rate limit or quota reached. Try gemini-helium or wait briefly."
                            else -> "Google Gemini returned HTTP ${resp.code}: ${errBody.take(160)}"
                        }
                        throw LlmProviderException(code, msg)
                    }
                } else {
                    val stream = resp.body?.byteStream()
                        ?: throw LlmProviderException("GEMINI_EMPTY_BODY", "Google Gemini returned an empty response body.")
                    val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data.isEmpty() || data == "[DONE]") continue
                        val chunkObj = try {
                            json.parseToJsonElement(data).jsonObject
                        } catch (_: Exception) {
                            continue
                        }
                        val cand = chunkObj["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                        val parts = cand?.get("content")?.jsonObject?.get("parts")?.jsonArray
                        val delta = buildString {
                            parts?.forEach { pEl ->
                                val po = pEl.jsonObject
                                if (po["thought"]?.jsonPrimitive?.booleanOrNull == true) return@forEach
                                po["text"]?.jsonPrimitive?.content?.let { append(it) }
                            }
                        }
                        chunkObj["usageMetadata"]?.jsonObject?.let { u ->
                            val p = u["promptTokenCount"]?.jsonPrimitive?.intOrNull ?: 0
                            val c = u["candidatesTokenCount"]?.jsonPrimitive?.intOrNull ?: 0
                            val t = u["totalTokenCount"]?.jsonPrimitive?.intOrNull ?: (p + c)
                            lastUsage = TokenStats(p, c, t)
                        }
                        if (delta.isNotEmpty()) {
                            emittedChars += delta.length
                            emit(CanonicalStreamChunk(deltaText = delta, usage = lastUsage))
                        } else if (lastUsage != null) {
                            emit(CanonicalStreamChunk(usage = lastUsage))
                        }
                    }
                }
            }
        } finally {
            cancelHandle?.dispose()
        }

        if (retryWithoutThinking) {
            streamGemini(apiKey, modelId, systemPrompt, messages, tuning, withThinking = false)
                .collect { emit(it) }
            return@flow
        }

        if (emittedChars == 0) {
            throw LlmProviderException(
                "GEMINI_EMPTY_OUTPUT",
                "Gemini model '$modelId' finished with zero visible text. Raise Max Output Tokens or select gemini-helium from the dropdown.",
            )
        }
    }

    private fun streamOpenAiFamily(
        pid: String,
        apiKey: String,
        baseUrl: String,
        modelId: String,
        systemPrompt: String,
        messages: List<CanonicalMessage>,
        tuning: TuningConfig,
    ): Flow<CanonicalStreamChunk> = flow {
        val useMaxCompletionTokens = pid == "openai" && (modelId.startsWith("gpt-5") || modelId.startsWith("gpt-6") || modelId.startsWith("o"))
        val payload = buildJsonObject {
            put("model", modelId)
            put("stream", true)
            if (pid in setOf("openai", "groq", "openrouter")) {
                put("stream_options", buildJsonObject { put("include_usage", true) })
            }
            if (useMaxCompletionTokens) {
                put("max_completion_tokens", tuning.maxOutputTokens)
            } else {
                put("max_tokens", tuning.maxOutputTokens)
                put("temperature", tuning.temperature)
                put("top_p", tuning.topP)
            }
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", systemPrompt) })
                for (m in messages) {
                    add(buildJsonObject { put("role", m.role); put("content", m.content) })
                }
            })
        }

        val reqBuilder = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(jsonMedia))
        if (apiKey.isNotEmpty()) reqBuilder.header("Authorization", "Bearer $apiKey")
        if (pid == "openrouter") {
            reqBuilder.header("X-Title", "German Uni Advisor Android")
        }

        val call = client.newCall(reqBuilder.build())
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) call.cancel()
        }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = SecretRedactor.redact(resp.body?.string().orEmpty())
                    val code = when (resp.code) {
                        401, 403 -> "${pid.uppercase()}_AUTH_ERROR"
                        404 -> "${pid.uppercase()}_MODEL_NOT_FOUND"
                        429 -> "${pid.uppercase()}_RATE_LIMIT"
                        else -> "${pid.uppercase()}_HTTP_${resp.code}"
                    }
                    throw LlmProviderException(code, "${specFor(pid).shortName} returned HTTP ${resp.code}: ${errBody.take(150)}")
                }
                val stream = resp.body?.byteStream()
                    ?: throw LlmProviderException("${pid.uppercase()}_EMPTY_BODY", "${specFor(pid).shortName} returned an empty response body.")
                val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") break
                    val obj = try {
                        json.parseToJsonElement(data).jsonObject
                    } catch (_: Exception) {
                        continue
                    }
                    val delta = obj["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                        ?.get("delta")?.jsonObject?.get("content")?.jsonPrimitive?.content.orEmpty()
                    val usage = obj["usage"]?.jsonObject?.let { u ->
                        val p = u["prompt_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                        val c = u["completion_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                        TokenStats(p, c, p + c)
                    }
                    if (delta.isNotEmpty() || usage != null) {
                        emit(CanonicalStreamChunk(deltaText = delta, usage = usage))
                    }
                }
            }
        } finally {
            cancelHandle?.dispose()
        }
    }

    private fun streamAnthropic(
        apiKey: String,
        baseUrl: String,
        modelId: String,
        systemPrompt: String,
        messages: List<CanonicalMessage>,
        tuning: TuningConfig,
    ): Flow<CanonicalStreamChunk> = flow {
        val payload = buildJsonObject {
            put("model", modelId)
            put("system", systemPrompt)
            put("max_tokens", tuning.maxOutputTokens)
            put("temperature", tuning.temperature.coerceAtMost(1.0))
            put("top_p", tuning.topP)
            put("stream", true)
            put("messages", buildJsonArray {
                for (m in messages) {
                    add(buildJsonObject { put("role", m.role); put("content", m.content) })
                }
            })
        }
        val req = Request.Builder()
            .url("$baseUrl/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        var pTok = 0
        var cTok = 0
        val call = client.newCall(req)
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) call.cancel()
        }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = SecretRedactor.redact(resp.body?.string().orEmpty())
                    val code = when (resp.code) {
                        401, 403 -> "ANTHROPIC_AUTH_ERROR"
                        429 -> "ANTHROPIC_RATE_LIMIT"
                        else -> "ANTHROPIC_HTTP_${resp.code}"
                    }
                    throw LlmProviderException(code, "Anthropic returned HTTP ${resp.code}: ${errBody.take(150)}")
                }
                val stream = resp.body?.byteStream()
                    ?: throw LlmProviderException("ANTHROPIC_EMPTY_BODY", "Anthropic returned an empty response body.")
                val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    val evt = try {
                        json.parseToJsonElement(data).jsonObject
                    } catch (_: Exception) {
                        continue
                    }
                    when (evt["type"]?.jsonPrimitive?.content) {
                        "message_start" -> pTok = evt["message"]?.jsonObject?.get("usage")?.jsonObject?.get("input_tokens")?.jsonPrimitive?.intOrNull ?: pTok
                        "message_delta" -> cTok = evt["usage"]?.jsonObject?.get("output_tokens")?.jsonPrimitive?.intOrNull ?: cTok
                        "content_block_delta" -> {
                            val txt = evt["delta"]?.jsonObject?.get("text")?.jsonPrimitive?.content.orEmpty()
                            if (txt.isNotEmpty()) emit(CanonicalStreamChunk(deltaText = txt))
                        }
                        "message_stop" -> emit(CanonicalStreamChunk(usage = TokenStats(pTok, cTok, pTok + cTok)))
                    }
                }
            }
        } finally {
            cancelHandle?.dispose()
        }
    }

    private fun JsonObject.unusedRef() = (this as JsonObject).keys
    private fun JsonPrimitive.unusedRef2() = this.content
}

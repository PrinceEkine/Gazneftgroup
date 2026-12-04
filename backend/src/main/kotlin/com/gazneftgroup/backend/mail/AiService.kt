package com.gazneftgroup.backend.mail

import com.gazneftgroup.backend.config.AppConfig
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClient

/**
 * AI writing + triage assistant. Meta Muse first (Standard mode only —
 * Contributor models may train on mailbox content), Gemini fallback.
 * API keys never leave the server. Prompts mirror the old proxy verbatim so
 * client parsing (JSON shapes, one-word priority) keeps working.
 */
@Service
class AiService(private val config: AppConfig) {

    private val log = LoggerFactory.getLogger(javaClass)
    // M-1: bound the wait on Muse/Gemini (generation can be slow; 90s is generous).
    private val http: RestClient = RestClient.builder()
        .requestFactory(
            org.springframework.http.client.SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(java.time.Duration.ofSeconds(10))
                setReadTimeout(java.time.Duration.ofSeconds(90))
            }
        )
        .build()

    companion object {
        private const val MUSE_API_URL = "https://api.meta.ai/v1/messages"
        private const val GEMINI_MODEL = "gemini-3-flash-preview"
        private const val GEMINI_API_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_MODEL:generateContent"
    }

    private data class TaskSpec(val prompt: String, val json: Boolean = false)

    /** Runs one assistant task. Throws [AiNotConfiguredException] (→ 501) or [AiUpstreamException] (→ 502). */
    fun assist(task: String?, subject: String?, body: String?, instruction: String?): String {
        val cleanSubject = clean(subject)
        val cleanBody = clean(body)
        val cleanInstruction = clean(instruction)
        val spec = when (task) {
            "summarize" -> TaskSpec("Please provide a concise 2-3 sentence summary of the following email.\nSubject: $cleanSubject\nBody: $cleanBody")
            "replies" -> TaskSpec(
                "Generate 3 short, context-aware reply suggestions for this email. Return ONLY valid JSON in this shape: {\"replies\": [\"...\", \"...\", \"...\"]}.\nSubject: $cleanSubject\nBody: $cleanBody",
                json = true
            )
            "priority" -> TaskSpec("Analyze the priority of this email. Return only one word: \"urgent\", \"normal\", or \"low\".\nSubject: $cleanSubject\nBody: $cleanBody")
            "deliverability" -> TaskSpec(
                "Analyze the following email for deliverability and spam risk. Provide a score 0-100 and suggestions.\nSubject: $cleanSubject\nBody (HTML): $cleanBody\nReturn ONLY valid JSON: {\"score\": number, \"riskLevel\": \"Low\" | \"Medium\" | \"High\", \"suggestions\": string[], \"spammyWordsFound\": string[]}",
                json = true
            )
            "write" -> TaskSpec("Write a complete, professional email body from these notes. Return ONLY the email body as plain paragraphs (no subject line, no quotation marks, no preamble).\nSubject: $cleanSubject\nNotes: ${cleanInstruction.ifEmpty { cleanBody }}")
            "rephrase" -> TaskSpec("Rewrite the following email body to sound ${cleanInstruction.ifEmpty { "more professional and polished" }}. Keep the same meaning and facts. Return ONLY the rewritten body as plain paragraphs.\n\n$cleanBody")
            "shorten" -> TaskSpec("Shorten the following email to its essentials without losing key facts or requests. Return ONLY the shortened body as plain paragraphs.\n\n$cleanBody")
            "expand" -> TaskSpec("Expand the following rough notes into a complete, polite email body. Return ONLY the email body as plain paragraphs.\n\n${cleanInstruction.ifEmpty { cleanBody }}")
            else -> throw IllegalArgumentException("Unknown AI task")
        }

        val useMuse = !config.modelApiKey.isNullOrBlank()
        if (!useMuse && config.geminiApiKey.isNullOrBlank()) {
            throw AiNotConfiguredException("AI is not configured on this server.")
        }
        try {
            return if (useMuse) callMuse(spec.prompt) else callGemini(spec.prompt, spec.json)
        } catch (e: AiNotConfiguredException) {
            throw e
        } catch (e: Exception) {
            log.error("AI assist error: {}", e.message)
            throw AiUpstreamException("The AI service is unavailable right now. Try again in a moment.")
        }
    }

    private fun clean(value: String?): String = (value ?: "").take(12000)

    // ------------------------------------------------------------------ Muse

    private fun callMuse(prompt: String, retries: Int = 3, delayMs: Long = 1000): String {
        try {
            val response = http.post().uri(MUSE_API_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer ${config.modelApiKey}")
                .body(
                    mapOf(
                        "model" to config.museModel,
                        "max_tokens" to 1024,
                        "messages" to listOf(mapOf("role" to "user", "content" to prompt))
                    )
                )
                .retrieve()
                .onStatus({ it.value() == 429 || it.value() == 503 || it.value() == 529 }) { _, _ ->
                    throw MuseRetryableException("muse-retryable")
                }
                .body(Map::class.java) as Map<*, *>
            @Suppress("UNCHECKED_CAST")
            val content = (response["content"] as? List<Map<String, Any>>) ?: emptyList()
            return content.filter { it["type"] == "text" }.mapNotNull { it["text"] as? String }.joinToString("")
        } catch (e: MuseRetryableException) {
            if (retries > 0) {
                Thread.sleep(delayMs)
                return callMuse(prompt, retries - 1, delayMs * 2)
            }
            throw e
        } catch (e: ResourceAccessException) {
            // Network blip — same retry policy as the old fetch TypeError path.
            if (retries > 0) {
                Thread.sleep(delayMs)
                return callMuse(prompt, retries - 1, delayMs * 2)
            }
            throw e
        }
    }

    // ----------------------------------------------------------------- Gemini

    private fun callGemini(prompt: String, json: Boolean, retries: Int = 3, delayMs: Long = 1000): String {
        try {
            val body = mutableMapOf<String, Any>(
                "contents" to listOf(mapOf("parts" to listOf(mapOf("text" to prompt))))
            )
            if (json) body["generationConfig"] = mapOf("responseMimeType" to "application/json")
            val response = http.post().uri("$GEMINI_API_URL?key=${config.geminiApiKey}")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(Map::class.java) as Map<*, *>
            @Suppress("UNCHECKED_CAST")
            val candidates = (response["candidates"] as? List<Map<String, Any>>) ?: emptyList()
            @Suppress("UNCHECKED_CAST")
            val parts = (candidates.firstOrNull()?.get("content") as? Map<String, Any>)?.get("parts") as? List<Map<String, Any>>
            return parts?.mapNotNull { it["text"] as? String }?.joinToString("") ?: ""
        } catch (e: Exception) {
            val msg = e.message ?: ""
            val retryable = msg.contains("429") || msg.contains("RESOURCE_EXHAUSTED") ||
                msg.contains("503") || msg.contains("UNAVAILABLE")
            if (retries > 0 && retryable) {
                Thread.sleep(delayMs)
                return callGemini(prompt, json, retries - 1, delayMs * 2)
            }
            throw e
        }
    }

    private class MuseRetryableException(message: String) : RuntimeException(message)
}

class AiNotConfiguredException(message: String) : RuntimeException(message)
class AiUpstreamException(message: String) : RuntimeException(message)

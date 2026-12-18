package com.voxa.android

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** Model names live here so they're easy to change. See console.groq.com/docs/models */
object Models {
    const val TRANSCRIBE = "whisper-large-v3-turbo"
    const val CLEANUP = "llama-3.1-8b-instant"
    const val COMMAND = "llama-3.3-70b-versatile"
}

class GroqClient(private val apiKey: String) {

    class GroqException(message: String) : Exception(message)

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val base = "https://api.groq.com/openai/v1"

    /** Blocking. Call from a background dispatcher. */
    fun transcribe(file: File, language: String, prompt: String): String {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", file.name, file.asRequestBody("audio/m4a".toMediaType()))
            .addFormDataPart("model", Models.TRANSCRIBE)
            .addFormDataPart("response_format", "json")
            .addFormDataPart("temperature", "0")
        if (language.isNotBlank()) body.addFormDataPart("language", language)
        if (prompt.isNotBlank()) body.addFormDataPart("prompt", prompt)

        val req = Request.Builder()
            .url("$base/audio/transcriptions")
            .header("Authorization", "Bearer $apiKey")
            .post(body.build())
            .build()

        return send(req).optString("text").trim()
    }

    /** Blocking. Call from a background dispatcher. */
    fun chat(model: String, system: String, user: String): String {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user))
        val payload = JSONObject()
            .put("model", model)
            .put("temperature", 0.2)
            .put("messages", messages)

        val req = Request.Builder()
            .url("$base/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val json = send(req)
        return json.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            .orEmpty()
            .trim()
    }

    private fun send(req: Request): JSONObject {
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw GroqException(errorMessage(resp.code, text))
            return JSONObject(text)
        }
    }

    private fun errorMessage(code: Int, body: String): String {
        val detail = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrNull()
        return when (code) {
            401 -> "Invalid Groq API key"
            413 -> "Recording too large"
            429 -> "Groq rate limit reached, try again shortly"
            else -> detail?.take(80) ?: "Groq error ($code)"
        }
    }
}

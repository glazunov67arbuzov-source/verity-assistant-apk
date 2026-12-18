package com.verity.assistant

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object FishAudioClient {
    val PRESET_MODELS = listOf("s3-pro-free", "s1", "speech-1.6", "speech-1.5")

    fun synthesizeToFile(
        context: Context,
        apiKey: String,
        model: String,
        referenceId: String,
        text: String
    ): File? {
        val cleanKey = apiKey.trim()
        val cleanText = text.trim()
        if (cleanKey.isBlank() || cleanText.isBlank()) return null

        val useModel = model.trim().ifBlank { "s3-pro-free" }
        val useRef = referenceId.trim()

        val conn = try {
            (URL("https://api.fish.audio/v1/tts").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 25000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $cleanKey")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("model", useModel)
            }
        } catch (_: Exception) {
            return null
        }

        return try {
            val payload = JSONObject().apply {
                put("text", cleanText)
                put("format", "mp3")
                put("normalize", true)
                put("latency", "balanced")
                if (useRef.isNotBlank()) {
                    put("reference_id", useRef)
                }
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

            if (conn.responseCode in 200..299) {
                val outFile = File(context.cacheDir, "verity_fish_${System.nanoTime()}.mp3")
                conn.inputStream.use { input ->
                    outFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                if (outFile.length() > 128L) outFile else {
                    outFile.delete()
                    null
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            try { conn.disconnect() } catch (_: Exception) {}
        }
    }
}

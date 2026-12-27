package com.heartlinmachado.sightline.content

import com.heartlinmachado.sightline.BuildConfig
import com.heartlinmachado.sightline.core.MiniJson
import com.heartlinmachado.sightline.core.StoryForm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends a story to the Sightline relay, which asks Claude to fill in the story form.
 * The headset never holds an API key; it only knows the relay's address.
 */
object RelayClient {
    class RelayException(message: String) : Exception(message)

    suspend fun read(story: String, question: String? = null, answer: String? = null): StoryForm {
        val body = MiniJson.write(
            buildMap {
                put("story", story)
                if (question != null && answer != null) { put("question", question); put("answer", answer) }
            }
        )
        val json = post("/story", body)
        val form = json["form"] as? Map<*, *> ?: throw RelayException("The relay sent back an empty form.")
        return StoryForm.fromMap(form)
    }

    /** Sends 16-bit mono audio to the relay for speech-to-text and returns what it heard. */
    suspend fun transcribe(pcm: ByteArray, rate: Int): String {
        val body = MiniJson.write(mapOf("audio" to android.util.Base64.encodeToString(pcm, android.util.Base64.NO_WRAP), "rate" to rate))
        return (post("/transcribe", body)["text"] as? String).orEmpty()
    }

    private const val UNREACHABLE =
        "Both Seats can't reach its story reader right now. Check the headset's internet connection and try again, or tap one of the examples: they work offline."

    private suspend fun post(path: String, body: String): Map<*, *> =
        withContext(Dispatchers.IO) {
            val conn = try {
                (URL(BuildConfig.RELAY_URL.trimEnd('/') + path).openConnection() as HttpURLConnection)
            } catch (e: IOException) {
                throw RelayException(UNREACHABLE)
            }
            try {
                conn.requestMethod = "POST"
                conn.connectTimeout = 8_000
                conn.readTimeout = 90_000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (BuildConfig.RELAY_TOKEN.isNotEmpty()) conn.setRequestProperty("X-Sightline-Token", BuildConfig.RELAY_TOKEN)
                conn.outputStream.use { it.write(body.toByteArray()) }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = runCatching { MiniJson.parse(text) as? Map<*, *> }.getOrNull()
                if (code !in 200..299) {
                    throw RelayException(json?.get("error") as? String ?: "The relay answered with error $code.")
                }
                json ?: throw RelayException("The relay sent back something unreadable.")
            } catch (e: IOException) {
                throw RelayException(UNREACHABLE)
            } finally {
                conn.disconnect()
            }
        }
}

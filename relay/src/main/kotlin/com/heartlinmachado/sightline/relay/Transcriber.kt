package com.heartlinmachado.sightline.relay

import com.heartlinmachado.sightline.core.MiniJson
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Base64

/**
 * Turns a spoken story into text with Google Cloud Speech-to-Text (v1, synchronous, up to 60 s).
 * On Cloud Run it signs in as the service's own account, so there is no extra key.
 * Locally it uses `gcloud auth print-access-token` and bills SIGHTLINE_GCP_PROJECT.
 * Audio is sent once and never written to disk or logs.
 */
class Transcriber(
    private val project: String? = System.getenv("SIGHTLINE_GCP_PROJECT"),
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
) {
    /** [pcm] is 16-bit little-endian mono audio at [rate] Hz. Returns the transcript, maybe empty. */
    fun transcribe(pcm: ByteArray, rate: Int): String {
        if (pcm.size / 2 > rate * MAX_SECONDS) throw StoryReadException("Keep it under $MAX_SECONDS seconds.")
        val body = MiniJson.write(
            mapOf(
                "config" to mapOf(
                    "encoding" to "LINEAR16",
                    "sampleRateHertz" to rate,
                    "languageCode" to "en-US",
                    "model" to "latest_long",
                    "enableAutomaticPunctuation" to true,
                    // Words people use in these stories, so they come out spelled right.
                    "speechContexts" to listOf(mapOf("phrases" to PHRASES)),
                ),
                "audio" to mapOf("content" to Base64.getEncoder().encodeToString(pcm)),
            )
        )
        val req = HttpRequest.newBuilder(URI("https://speech.googleapis.com/v1/speech:recognize"))
            .timeout(Duration.ofSeconds(60))
            .header("Content-Type", "application/json; charset=utf-8")
            .header("Authorization", "Bearer ${accessToken()}")
            .apply { if (project != null) header("x-goog-user-project", project) }
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val res = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (res.statusCode() !in 200..299) {
            System.err.println("speech-to-text failed: HTTP ${res.statusCode()}") // no audio or text in logs
            throw StoryReadException("Speech recognition isn't working right now. You can type the story instead.")
        }
        return parseTranscript(res.body())
    }

    private fun accessToken(): String {
        metadataToken()?.let { return it }
        val p = ProcessBuilder("gcloud", "auth", "print-access-token").redirectErrorStream(false).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        if (p.waitFor() != 0 || out.isEmpty()) throw IllegalStateException("No Google Cloud credentials for speech-to-text.")
        return out
    }

    private fun metadataToken(): String? = runCatching {
        val req = HttpRequest.newBuilder(URI("http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token"))
            .timeout(Duration.ofSeconds(2)).header("Metadata-Flavor", "Google").GET().build()
        val res = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (res.statusCode() != 200) null else (MiniJson.parse(res.body()) as Map<*, *>)["access_token"] as? String
    }.getOrNull()

    companion object {
        const val MAX_SECONDS = 59
        val PHRASES = listOf("cyclist", "pedestrian", "stop sign", "A-pillar", "pillar", "passenger side", "driver side", "crosswalk", "T-junction", "intersection", "mph")

        /** Joins the best alternative of each result. Exposed for tests. */
        fun parseTranscript(json: String): String {
            val root = MiniJson.parse(json) as? Map<*, *> ?: return ""
            val results = root["results"] as? List<*> ?: return ""
            return results.mapNotNull { r ->
                (((r as? Map<*, *>)?.get("alternatives") as? List<*>)?.firstOrNull() as? Map<*, *>)?.get("transcript") as? String
            }.joinToString(" ") { it.trim() }.trim()
        }
    }
}

package com.heartlinmachado.sightline.relay

import com.heartlinmachado.sightline.core.MiniJson
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/**
 * A tiny relay between the headset and Claude, so the API key never ships in the app.
 * POST /story  {"story": "...", "question": "...?", "answer": "...?"}  ->  {"form": {...}}
 * POST /transcribe  {"audio": base64 16-bit mono PCM, "rate": 16000}  ->  {"text": "..."}
 * Stories are passed straight to the model and never written to disk or logs.
 *
 * Env: ANTHROPIC_API_KEY (or another SDK credential), SIGHTLINE_RELAY_TOKEN (optional shared
 * secret the app sends as X-Sightline-Token), HOST (default 127.0.0.1), PORT (default 8787),
 * SIGHTLINE_DAILY_CAP (stories per day for this instance, default 300),
 * SIGHTLINE_PER_MINUTE (stories per minute per caller, default 6).
 * The token ships inside the app, so it only keeps out casual traffic; the caps bound the cost.
 */
fun main() {
    val host = System.getenv("HOST") ?: "127.0.0.1"
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8787
    val token = System.getenv("SIGHTLINE_RELAY_TOKEN")?.takeIf { it.isNotBlank() }
    val limits = Limits(
        daily = System.getenv("SIGHTLINE_DAILY_CAP")?.toIntOrNull() ?: 300,
        perMinute = System.getenv("SIGHTLINE_PER_MINUTE")?.toIntOrNull() ?: 6,
    )
    val speechLimits = Limits(
        daily = System.getenv("SIGHTLINE_DAILY_CAP")?.toIntOrNull() ?: 300,
        perMinute = System.getenv("SIGHTLINE_PER_MINUTE")?.toIntOrNull() ?: 6,
    )
    val reader = StoryReader()
    val transcriber = Transcriber()

    val server = HttpServer.create(InetSocketAddress(host, port), 0)
    server.executor = Executors.newFixedThreadPool(4)
    server.createContext("/health") { ex -> reply(ex, 200, mapOf("ok" to true)) }
    server.createContext("/story") { ex ->
        try {
            if (ex.requestMethod != "POST") return@createContext reply(ex, 405, mapOf("error" to "Use POST."))
            if (token != null && ex.requestHeaders.getFirst("X-Sightline-Token") != token) {
                return@createContext reply(ex, 401, mapOf("error" to "Wrong or missing relay token."))
            }
            limits.check(callerOf(ex))?.let { return@createContext reply(ex, 429, mapOf("error" to it)) }
            val bytes = ex.requestBody.readNBytes(MAX_BODY + 1)
            if (bytes.size > MAX_BODY) return@createContext reply(ex, 413, mapOf("error" to "Story is too long."))
            val body = MiniJson.parse(bytes.toString(Charsets.UTF_8)) as? Map<*, *>
            val story = (body?.get("story") as? String)?.trim().orEmpty()
            if (story.isEmpty()) return@createContext reply(ex, 400, mapOf("error" to "Send a story."))
            if (story.length > MAX_STORY) return@createContext reply(ex, 413, mapOf("error" to "Keep the story under $MAX_STORY characters."))
            val form = reader.readJson(story, body?.get("question") as? String, body?.get("answer") as? String)
            reply(ex, 200, mapOf("form" to MiniJson.parse(form)))
        } catch (e: StoryReadException) {
            reply(ex, 502, mapOf("error" to e.message))
        } catch (e: com.anthropic.errors.UnauthorizedException) {
            System.err.println("story request failed: the Claude credential was refused")
            reply(ex, 503, mapOf("error" to "The relay's Claude credential isn't working. The relay owner needs to fix it."))
        } catch (e: Exception) {
            System.err.println("story request failed: ${e.javaClass.simpleName}") // no story text in logs
            reply(ex, 500, mapOf("error" to "The relay couldn't read that story. Try again."))
        }
    }
    server.createContext("/transcribe") { ex ->
        try {
            if (ex.requestMethod != "POST") return@createContext reply(ex, 405, mapOf("error" to "Use POST."))
            if (token != null && ex.requestHeaders.getFirst("X-Sightline-Token") != token) {
                return@createContext reply(ex, 401, mapOf("error" to "Wrong or missing relay token."))
            }
            speechLimits.check(callerOf(ex))?.let { return@createContext reply(ex, 429, mapOf("error" to it)) }
            val bytes = ex.requestBody.readNBytes(MAX_AUDIO_BODY + 1)
            if (bytes.size > MAX_AUDIO_BODY) return@createContext reply(ex, 413, mapOf("error" to "That recording is too long. Keep it under a minute."))
            val body = MiniJson.parse(bytes.toString(Charsets.UTF_8)) as? Map<*, *>
            val audio = (body?.get("audio") as? String)?.let { runCatching { java.util.Base64.getDecoder().decode(it) }.getOrNull() }
            val rate = (body?.get("rate") as? Number)?.toInt() ?: 16000
            if (audio == null || audio.size < 3200 || rate !in 8000..48000) return@createContext reply(ex, 400, mapOf("error" to "Send a recording."))
            reply(ex, 200, mapOf("text" to transcriber.transcribe(audio, rate)))
        } catch (e: StoryReadException) {
            reply(ex, 502, mapOf("error" to e.message))
        } catch (e: Exception) {
            System.err.println("transcribe request failed: ${e.javaClass.simpleName}")
            reply(ex, 500, mapOf("error" to "The relay couldn't hear that. Try again or type the story."))
        }
    }
    server.start()
    println("Sightline relay on http://$host:$port (token ${if (token != null) "required" else "off"})")
}

/** Simple in-memory caps: one instance, so counts are per instance (deploy with max 1 instance). */
class Limits(private val daily: Int, private val perMinute: Int, private val clock: () -> Long = System::currentTimeMillis) {
    private var day = -1L
    private var usedToday = 0
    private val recent = HashMap<String, ArrayDeque<Long>>()

    /** Returns an error message if this caller is over a limit, otherwise counts the request and returns null. */
    @Synchronized fun check(caller: String): String? {
        val now = clock()
        val today = now / 86_400_000L
        if (today != day) { day = today; usedToday = 0; recent.clear() }
        if (usedToday >= daily) return "The relay has read its $daily stories for today. Try again tomorrow."
        val q = recent.getOrPut(caller) { ArrayDeque() }
        while (q.isNotEmpty() && now - q.first() >= 60_000L) q.removeFirst()
        if (q.size >= perMinute) return "That's a lot of stories in a minute. Wait a moment and try again."
        q.addLast(now); usedToday++
        return null
    }
}

private val trustedHops = System.getenv("SIGHTLINE_TRUSTED_PROXY_HOPS")?.toIntOrNull()?.coerceAtLeast(1) ?: 1

private fun callerOf(ex: HttpExchange): String =
    callerFrom(ex.requestHeaders.getFirst("X-Forwarded-For"), ex.remoteAddress.address.hostAddress, trustedHops)

/**
 * Who to count a request against. Google's front end appends the client address to
 * X-Forwarded-For, so anything a client puts at the start of the header is ignored. Counting
 * from the right: 1 for Cloud Run reached directly; 2 behind an external load balancer, which
 * appends its own address after the client's. Falls back to the socket address.
 */
fun callerFrom(forwardedFor: String?, remote: String, trustedHops: Int = 1): String {
    val parts = forwardedFor?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    return parts.getOrNull(parts.size - trustedHops) ?: remote
}

private const val MAX_BODY = 8 * 1024
private const val MAX_AUDIO_BODY = 3 * 1024 * 1024
private const val MAX_STORY = 2000

private fun reply(ex: HttpExchange, code: Int, body: Any) {
    val out = MiniJson.write(body).toByteArray()
    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
    ex.sendResponseHeaders(code, out.size.toLong())
    ex.responseBody.use { it.write(out) }
}

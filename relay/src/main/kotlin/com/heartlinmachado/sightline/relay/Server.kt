package com.heartlinmachado.sightline.relay

import com.heartlinmachado.sightline.core.MiniJson
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/**
 * A tiny relay between the headset and Claude, so the API key never ships in the app.
 * POST /story  {"story": "...", "question": "...?", "answer": "...?"}  ->  {"form": {...}}
 * Stories are passed straight to the model and never written to disk or logs.
 *
 * Env: ANTHROPIC_API_KEY (or another SDK credential), SIGHTLINE_RELAY_TOKEN (optional shared
 * secret the app sends as X-Sightline-Token), HOST (default 127.0.0.1), PORT (default 8787).
 */
fun main() {
    val host = System.getenv("HOST") ?: "127.0.0.1"
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8787
    val token = System.getenv("SIGHTLINE_RELAY_TOKEN")?.takeIf { it.isNotBlank() }
    val reader = StoryReader()

    val server = HttpServer.create(InetSocketAddress(host, port), 0)
    server.executor = Executors.newFixedThreadPool(4)
    server.createContext("/health") { ex -> reply(ex, 200, mapOf("ok" to true)) }
    server.createContext("/story") { ex ->
        try {
            if (ex.requestMethod != "POST") return@createContext reply(ex, 405, mapOf("error" to "Use POST."))
            if (token != null && ex.requestHeaders.getFirst("X-Sightline-Token") != token) {
                return@createContext reply(ex, 401, mapOf("error" to "Wrong or missing relay token."))
            }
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
        } catch (e: Exception) {
            System.err.println("story request failed: ${e.javaClass.simpleName}") // no story text in logs
            reply(ex, 500, mapOf("error" to "The relay couldn't read that story. Try again."))
        }
    }
    server.start()
    println("Sightline relay on http://$host:$port (token ${if (token != null) "required" else "off"})")
}

private const val MAX_BODY = 8 * 1024
private const val MAX_STORY = 2000

private fun reply(ex: HttpExchange, code: Int, body: Any) {
    val out = MiniJson.write(body).toByteArray()
    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
    ex.sendResponseHeaders(code, out.size.toLong())
    ex.responseBody.use { it.write(out) }
}

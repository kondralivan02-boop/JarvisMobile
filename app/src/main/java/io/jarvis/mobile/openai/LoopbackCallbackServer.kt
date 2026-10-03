package io.jarvis.mobile.openai

import java.net.ServerSocket
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

class LoopbackCallbackServer : AutoCloseable {
    private val server = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))

    val redirectUri: String = "http://127.0.0.1:${server.localPort}/auth/callback"

    fun awaitCallback(timeoutMs: Int = 180_000): Map<String, String> {
        server.soTimeout = timeoutMs
        server.accept().use { socket ->
            val reader = socket.getInputStream().bufferedReader()
            val requestLine = reader.readLine() ?: error("Empty OAuth callback")
            val path = requestLine.split(' ').getOrNull(1) ?: error("Malformed callback")
            val uri = URI("http://127.0.0.1$path")
            val params = parseQuery(uri.rawQuery.orEmpty())

            val body = "Jarvis Mobile: OpenAI sign-in received. You can return to the app."
            val bytes = body.toByteArray(Charsets.UTF_8)
            val response = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: text/plain; charset=utf-8\r\n")
                append("Content-Length: ${bytes.size}\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.UTF_8) + bytes
            socket.getOutputStream().write(response)
            socket.getOutputStream().flush()
            return params
        }
    }

    override fun close() {
        runCatching { server.close() }
    }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&')
            .filter { it.isNotBlank() }
            .associate { item ->
                val parts = item.split('=', limit = 2)
                decode(parts[0]) to decode(parts.getOrElse(1) { "" })
            }

    private fun decode(value: String): String =
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
}

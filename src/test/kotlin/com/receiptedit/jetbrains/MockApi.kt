package com.receiptedit.jetbrains

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList

/** A local HTTP server that answers with queued responses and records every request. */
class MockApi : AutoCloseable {
    class Reply(val status: Int, val body: ByteArray, val headers: Map<String, String> = emptyMap())

    class Seen(val method: String, val path: String, val headers: Map<String, String>, val body: String)

    private val replies = ConcurrentLinkedQueue<Reply>()
    val requests = CopyOnWriteArrayList<Seen>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    init {
        server.createContext("/") { exchange ->
            val headers = exchange.requestHeaders.entries.associate { (key, values) -> key.lowercase() to values.joinToString(",") }
            val body = exchange.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            requests.add(Seen(exchange.requestMethod, exchange.requestURI.rawPath, headers, body))
            val reply = replies.poll() ?: Reply(500, "{\"error\":{\"code\":\"NO_REPLY\",\"message\":\"No queued reply\"}}".toByteArray())
            reply.headers.forEach { (key, value) -> exchange.responseHeaders.add(key, value) }
            if (!reply.headers.keys.any { it.equals("content-type", ignoreCase = true) }) {
                exchange.responseHeaders.add("Content-Type", "application/json")
            }
            exchange.sendResponseHeaders(reply.status, if (reply.body.isEmpty()) -1 else reply.body.size.toLong())
            if (reply.body.isNotEmpty()) exchange.responseBody.use { it.write(reply.body) }
            exchange.close()
        }
        server.start()
    }

    val baseUrl: String get() = "http://127.0.0.1:${server.address.port}"

    fun json(status: Int, body: String, headers: Map<String, String> = emptyMap()): MockApi {
        replies.add(Reply(status, body.toByteArray(StandardCharsets.UTF_8), headers))
        return this
    }

    fun bytes(status: Int, body: ByteArray, headers: Map<String, String>): MockApi {
        replies.add(Reply(status, body, headers))
        return this
    }

    override fun close() {
        server.stop(0)
    }
}

package com.genjarvis.core

import android.content.Context
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Small bounded HTTP/1.1 server; no embedded web framework or cloud dependency. */
class LocalServer(private val context: Context, val port: Int = 8787) : AutoCloseable {
    private val store = CoreStore(context)
    private val pairing = PairingStore(context)
    private val commands = CommandProcessor(context, store)
    private val workers = ThreadPoolExecutor(
        4, 12, 60L, TimeUnit.SECONDS, ArrayBlockingQueue(64),
        { task -> Thread(task, "jarvis-http-worker").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()
    )
    private val attempts = ConcurrentHashMap<String, MutableList<Long>>()
    private val webSockets = ConcurrentHashMap.newKeySet<WebSocketSession>()
    @Volatile private var socket: ServerSocket? = null
    @Volatile private var serving = false
    @Volatile private var lastMotion = JSONObject().put("x", 0).put("y", 0).put("timestamp", 0)

    fun start() {
        check(!serving) { "Server already running" }
        val listener = ServerSocket()
        listener.reuseAddress = true
        listener.bind(InetSocketAddress(port))
        socket = listener
        serving = true
        Thread({
            while (serving) {
                try {
                    val client = listener.accept()
                    client.soTimeout = 30_000
                    try { workers.execute { handle(client) } }
                    catch (_: RejectedExecutionException) { runCatching { client.close() } }
                } catch (e: Exception) {
                    if (serving) android.util.Log.e(TAG, "Accept failed", e)
                }
            }
        }, "jarvis-http-accept").apply { isDaemon = true; start() }
    }

    fun pairingPin(): String = pairing.currentPin()
    fun isRunning(): Boolean = serving && socket?.isClosed == false

    override fun close() {
        serving = false
        webSockets.toList().forEach { it.close() }
        webSockets.clear()
        runCatching { socket?.close() }
        socket = null
        workers.shutdownNow()
        runCatching { workers.awaitTermination(2, TimeUnit.SECONDS) }
    }

    private fun handle(client: Socket) {
        client.use { connection ->
            try {
                val input = BufferedInputStream(connection.getInputStream())
                val request = readRequest(input, connection.inetAddress) ?: return
                if (!isLocalPeer(request.remote)) return send(connection, 403, json("Local network only"))
                val host = request.headers["host"] ?: return send(connection, 400, json("Host header required"))
                if (!validHost(host)) return send(connection, 403, json("Host is not permitted"))
                val origin = request.headers["origin"]
                if (origin != null && !validOrigin(origin, host)) return send(connection, 403, json("Origin is not permitted"))
                if (request.method == "GET" && request.path.substringBefore('?') == "/ws") {
                    serveWebSocket(request, connection, input)
                    return
                }
                if (request.method == "OPTIONS") return send(connection, 204, byteArrayOf(), origin)
                route(request, connection, origin)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Request failed", e)
                runCatching { send(connection, 500, json("Internal server error")) }
            }
        }
    }

    private fun route(request: Request, client: Socket, origin: String?) {
        val path = request.path.substringBefore('?')
        when {
            request.method == "GET" && path == "/health" -> send(client, 200, "{\"ok\":true}".toByteArray(), origin)
            request.method == "GET" && path == "/api/local/pairing" -> {
                if (!request.remote.isLoopbackAddress) send(client, 403, json("Local device only"), origin)
                else send(client, 200, JSONObject().put("pin", pairing.currentPin()).put("expiresAt", pairing.currentPinExpiresAt()).toString().toByteArray(), origin)
            }
            request.method == "GET" && (path == "/" || path == "/index.html") -> asset(client, "www/index.html", "text/html; charset=utf-8", origin)
            request.method == "GET" && path == "/app.css" -> asset(client, "www/app.css", "text/css; charset=utf-8", origin)
            request.method == "GET" && path == "/app.js" -> asset(client, "www/app.js", "text/javascript; charset=utf-8", origin)
            request.method == "GET" && path == "/remote/tv.html" -> asset(client, "www/tv.html", "text/html; charset=utf-8", origin)
            request.method == "POST" && path == "/api/pair" -> pair(request, client, origin)
            request.method == "GET" && path == "/api/status" -> authorized(request, client, origin) {
                val response = commands.status()
                    .put("server", JSONObject().put("running", isRunning()).put("port", port).put("mdns", "GenJarvis._http._tcp.local"))
                    .put("devices", pairing.devices())
                send(client, 200, response.toString().toByteArray(), origin)
            }
            request.method == "GET" && path == "/api/notes" -> authorized(request, client, origin) {
                send(client, 200, JSONObject().put("notes", store.notes()).toString().toByteArray(), origin)
            }
            request.method == "GET" && path == "/api/reminders" -> authorized(request, client, origin) {
                send(client, 200, JSONObject().put("reminders", store.reminders()).toString().toByteArray(), origin)
            }
            request.method == "GET" && path == "/api/lessons" -> authorized(request, client, origin) {
                send(client, 200, store.lessons().toString().toByteArray(), origin)
            }
            request.method == "GET" && path == "/api/remote/state" -> authorized(request, client, origin) {
                send(client, 200, JSONObject().put("motion", lastMotion).toString().toByteArray(), origin)
            }
            request.method == "POST" && path == "/api/unpair" -> authorized(request, client, origin) {
                val bearer = request.headers["authorization"]?.substringAfter(' ') ?: ""
                val revoked = pairing.revoke(bearer)
                send(client, 200, JSONObject().put("ok", revoked).put("message", if (revoked) "Bu cihazın erişimi kaldırıldı." else "Oturum zaten kaldırılmış.").toString().toByteArray(), origin)
            }
            request.method == "POST" && path == "/api/command" -> authorized(request, client, origin) {
                val text = bodyObject(request).optString("text", "")
                val response = commands.execute(text)
                if (response.optBoolean("ok")) android.util.Log.i(TAG, "Command completed: ${text.take(80)}")
                send(client, 200, response.toString().toByteArray(), origin)
            }
            request.method == "POST" && path == "/api/teach" -> authorized(request, client, origin) {
                val body = bodyObject(request)
                val kind = body.optString("kind", "")
                val text = body.optString("text", "")
                try {
                    store.putLesson(kind, text)
                    send(client, 200, JSONObject().put("ok", true).put("message", "Eğitim bilgisi telefona kaydedildi.").toString().toByteArray(), origin)
                } catch (e: IllegalArgumentException) {
                    send(client, 400, JSONObject().put("ok", false).put("message", e.message).toString().toByteArray(), origin)
                }
            }
            request.method == "POST" && path == "/api/remote/motion" -> authorized(request, client, origin) {
                val body = bodyObject(request)
                val x = body.optDouble("x", Double.NaN)
                val y = body.optDouble("y", Double.NaN)
                if (!x.isFinite() || !y.isFinite() || abs(x) > 100.0 || abs(y) > 100.0) {
                    send(client, 400, JSONObject().put("ok", false).put("message", "Hareket değerleri geçersiz.").toString().toByteArray(), origin)
                } else {
                    lastMotion = JSONObject().put("x", x).put("y", y).put("timestamp", System.currentTimeMillis())
                    broadcast(JSONObject().put("type", "motion").put("motion", lastMotion))
                    send(client, 200, JSONObject().put("ok", true).put("motion", lastMotion).toString().toByteArray(), origin)
                }
            }
            request.method == "POST" && path == "/api/remote/click" -> authorized(request, client, origin) {
                val body = bodyObject(request)
                val action = body.optString("action", "click")
                if (action !in setOf("click", "double", "hold", "back", "home", "reset")) {
                    send(client, 400, JSONObject().put("ok", false).put("message", "Uzak eylem geçersiz.").toString().toByteArray(), origin)
                } else {
                    broadcast(JSONObject().put("type", "click").put("action", action).put("timestamp", System.currentTimeMillis()))
                    send(client, 200, JSONObject().put("ok", true).put("action", action).toString().toByteArray(), origin)
                }
            }
            else -> send(client, 404, json("Not found"), origin)
        }
    }

    private fun serveWebSocket(request: Request, client: Socket, input: InputStream) {
        val headers = request.headers
        val protocols = headers["sec-websocket-protocol"]?.split(',')?.map { it.trim() }.orEmpty()
        if (!headers["upgrade"].equals("websocket", ignoreCase = true) ||
            !(headers["connection"] ?: "").contains("upgrade", ignoreCase = true) ||
            headers["sec-websocket-version"] != "13" || "jarvis-v1" !in protocols) {
            send(client, 400, json("Invalid WebSocket upgrade"))
            return
        }
        val key = headers["sec-websocket-key"] ?: run { send(client, 400, json("Missing WebSocket key")); return }
        val tokenFromHeader = headers["authorization"]?.let { value ->
            if (value.startsWith("Bearer ", ignoreCase = true)) value.substringAfter(' ') else null
        }
        val tokenFromProtocol = protocols.firstOrNull { it.startsWith("auth.") }?.removePrefix("auth.")
        if (!pairing.isAuthorized(tokenFromHeader ?: tokenFromProtocol)) {
            send(client, 401, JSONObject().put("ok", false).put("message", "Eşleştirme gerekli.").toString().toByteArray())
            return
        }
        val keyBytes = runCatching { Base64.getDecoder().decode(key) }.getOrNull()
        if (keyBytes == null || keyBytes.size != 16) { send(client, 400, json("Invalid WebSocket key")); return }
        val accept = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(StandardCharsets.ISO_8859_1))
        )
        val response = ("HTTP/1.1 101 Switching Protocols\r\n" +
            "Upgrade: websocket\r\nConnection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: $accept\r\nSec-WebSocket-Protocol: jarvis-v1\r\n\r\n")
            .toByteArray(StandardCharsets.ISO_8859_1)
        val output = client.getOutputStream()
        output.write(response); output.flush()
        val session = WebSocketSession(client, output)
        webSockets.add(session)
        session.sendJson(JSONObject().put("type", "status").put("status", commands.status()))
        session.sendJson(JSONObject().put("type", "motion").put("motion", lastMotion))
        try {
            val stream = DataInputStream(input)
            while (serving && !client.isClosed) {
                val frame = readWebSocketFrame(stream) ?: break
                when (frame.opcode) {
                    0x8 -> { session.close(); break }
                    0x9 -> session.sendFrame(0xA, frame.payload)
                    0xA -> Unit
                    0x1 -> handleWebSocketMessage(session, String(frame.payload, StandardCharsets.UTF_8))
                    else -> throw IllegalArgumentException("Unsupported WebSocket opcode")
                }
            }
        } catch (e: SocketTimeoutException) {
            android.util.Log.d(TAG, "WebSocket idle timeout")
        } catch (e: Exception) {
            android.util.Log.d(TAG, "WebSocket closed: ${e.message}")
        } finally {
            webSockets.remove(session)
            session.close()
        }
    }

    private fun handleWebSocketMessage(session: WebSocketSession, raw: String) {
        if (raw.length > MAX_WS_MESSAGE) { session.close(); return }
        val message = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (message.optString("type")) {
            "ping" -> session.sendJson(JSONObject().put("type", "pong").put("timestamp", System.currentTimeMillis()))
            "command" -> {
                val result = commands.execute(message.optString("text", ""))
                session.sendJson(JSONObject().put("type", "command_result").put("id", message.optString("id")).put("result", result))
            }
            "motion" -> {
                val x = message.optDouble("x", Double.NaN)
                val y = message.optDouble("y", Double.NaN)
                if (x.isFinite() && y.isFinite() && abs(x) <= 100.0 && abs(y) <= 100.0) {
                    lastMotion = JSONObject().put("x", x).put("y", y).put("timestamp", System.currentTimeMillis())
                    broadcast(JSONObject().put("type", "motion").put("motion", lastMotion))
                }
            }
            "click" -> {
                val action = message.optString("action", "click")
                if (action in setOf("click", "double", "hold", "back", "home", "reset")) {
                    broadcast(JSONObject().put("type", "click").put("action", action).put("timestamp", System.currentTimeMillis()))
                }
            }
            "hello" -> session.sendJson(JSONObject().put("type", "status").put("status", commands.status()))
        }
    }

    private fun readWebSocketFrame(input: DataInputStream): WebSocketFrame? {
        val first = input.read()
        if (first < 0) return null
        val second = input.readUnsignedByte()
        val final = (first and 0x80) != 0
        val opcode = first and 0x0F
        val masked = (second and 0x80) != 0
        if (!final || !masked) throw IllegalArgumentException("Fragmented or unmasked WebSocket frame")
        var length = (second and 0x7F).toLong()
        if (length == 126L) length = input.readUnsignedShort().toLong()
        else if (length == 127L) length = input.readLong()
        if (length < 0 || length > MAX_WS_MESSAGE) throw IllegalArgumentException("WebSocket frame too large")
        val mask = ByteArray(4)
        input.readFully(mask)
        val payload = ByteArray(length.toInt())
        input.readFully(payload)
        for (index in payload.indices) payload[index] = (payload[index].toInt() xor mask[index % 4].toInt()).toByte()
        return WebSocketFrame(opcode, payload)
    }

    private fun broadcast(message: JSONObject) { webSockets.toList().forEach { it.sendJson(message) } }

    private data class WebSocketFrame(val opcode: Int, val payload: ByteArray)

    private inner class WebSocketSession(private val client: Socket, private val output: OutputStream) {
        @Volatile private var closed = false
        private val lock = Any()

        fun sendJson(value: JSONObject) = sendFrame(0x1, value.toString().toByteArray(StandardCharsets.UTF_8))

        fun sendFrame(opcode: Int, payload: ByteArray) {
            synchronized(lock) {
                if (closed) return
                try {
                    output.write(0x80 or opcode)
                    when {
                        payload.size < 126 -> output.write(payload.size)
                        payload.size <= 0xFFFF -> {
                            output.write(126); output.write((payload.size shr 8) and 0xFF); output.write(payload.size and 0xFF)
                        }
                        else -> {
                            output.write(127)
                            for (shift in 56 downTo 0 step 8) output.write((payload.size.toLong() shr shift).toInt() and 0xFF)
                        }
                    }
                    output.write(payload); output.flush()
                } catch (_: Exception) {
                    closed = true
                    runCatching { client.close() }
                }
            }
        }

        fun close() {
            synchronized(lock) {
                if (closed) return
                runCatching { output.write(byteArrayOf(0x88.toByte(), 0x00)); output.flush() }
                closed = true
                runCatching { client.close() }
            }
        }
    }

    private fun pair(request: Request, client: Socket, origin: String?) {
        val now = System.currentTimeMillis()
        val ip = request.remote.hostAddress ?: "unknown"
        val recent = attempts.computeIfAbsent(ip) { mutableListOf() }
        synchronized(recent) {
            recent.removeAll { now - it > 60_000 }
            if (recent.size >= 6) {
                send(client, 429, JSONObject().put("ok", false).put("message", "Çok sayıda eşleştirme denemesi. Bir dakika bekle.").toString().toByteArray(), origin)
                return
            }
            recent.add(now)
        }
        val body = try { bodyObject(request) } catch (_: Exception) {
            send(client, 400, JSONObject().put("ok", false).put("message", "JSON gövdesi geçersiz.").toString().toByteArray(), origin)
            return
        }
        val token = pairing.pair(body.optString("pin", ""), body.optString("device", "Yerel cihaz"))
        if (token == null) {
            send(client, 401, JSONObject().put("ok", false).put("message", "PIN hatalı, süresi dolmuş veya cihaz sınırı dolu.").toString().toByteArray(), origin)
            return
        }
        send(client, 200, JSONObject().put("ok", true).put("token", token).put("message", "Cihaz eşleştirildi. Token'ı güvenli ve yalnızca bu cihazda sakla.").toString().toByteArray(), origin)
    }

    private inline fun authorized(request: Request, client: Socket, origin: String?, block: () -> Unit) {
        val header = request.headers["authorization"] ?: ""
        val token = if (header.startsWith("Bearer ", ignoreCase = true)) header.substring(7).trim() else null
        if (!pairing.isAuthorized(token)) {
            send(client, 401, JSONObject().put("ok", false).put("message", "Eşleştirme gerekli.").toString().toByteArray(), origin)
            return
        }
        block()
    }

    private fun bodyObject(request: Request): JSONObject {
        require(request.body.size <= MAX_BODY) { "Request body too large" }
        return JSONObject(String(request.body, StandardCharsets.UTF_8))
    }

    private fun asset(client: Socket, name: String, contentType: String, origin: String?) {
        val data = try { context.assets.open(name).use { it.readBytes() } } catch (_: Exception) {
            return send(client, 404, json("Missing UI asset"), origin)
        }
        send(client, 200, data, origin, contentType)
    }

    private fun readRequest(input: InputStream, remote: InetAddress): Request? {
        val headerBytes = ByteArrayOutputStream()
        var matched = 0
        val delimiter = byteArrayOf(13, 10, 13, 10)
        while (headerBytes.size() < MAX_HEADER) {
            val value = input.read()
            if (value < 0) return null
            headerBytes.write(value)
            if (value.toByte() == delimiter[matched]) matched++ else matched = if (value.toByte() == delimiter[0]) 1 else 0
            if (matched == delimiter.size) break
        }
        if (matched != delimiter.size) throw IllegalArgumentException("Request headers too large")
        val headerText = String(headerBytes.toByteArray(), StandardCharsets.ISO_8859_1)
        val lines = headerText.split("\r\n")
        val start = lines.firstOrNull()?.split(' ', limit = 3) ?: return null
        if (start.size < 2) throw IllegalArgumentException("Malformed request line")
        val headers = HashMap<String, String>()
        lines.drop(1).filter { it.contains(':') }.forEach { line ->
            val index = line.indexOf(':')
            headers[line.substring(0, index).trim().lowercase()] = line.substring(index + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length < 0 || length > MAX_BODY) throw IllegalArgumentException("Invalid body length")
        if ((headers["transfer-encoding"] ?: "").isNotBlank()) throw IllegalArgumentException("Transfer-Encoding is unsupported")
        val body = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(body, offset, length - offset)
            if (read < 0) throw IllegalArgumentException("Incomplete body")
            offset += read
        }
        val target = URLDecoder.decode(start[1].replace("+", "%2B"), "UTF-8")
        return Request(start[0].uppercase(), target, headers, body, remote)
    }

    private fun isLocalPeer(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress) return true
        val literal = address.hostAddress?.substringBefore('%')?.lowercase() ?: return false
        return literal.startsWith("fc") || literal.startsWith("fd")
    }

    private fun validHost(raw: String): Boolean {
        val value = raw.trim()
        val host: String
        val portValue: String?
        if (value.startsWith("[")) {
            val end = value.indexOf(']')
            if (end < 0) return false
            host = value.substring(1, end).lowercase()
            portValue = value.substring(end + 1).removePrefix(":").takeIf { it.isNotEmpty() }
        } else {
            val first = value.indexOf(':')
            val last = value.lastIndexOf(':')
            if (first >= 0 && first == last) {
                host = value.substring(0, first).lowercase()
                portValue = value.substring(first + 1)
            } else {
                host = value.lowercase()
                portValue = null
            }
        }
        if (portValue != null && portValue.toIntOrNull() != port) return false
        if (host == "localhost" || host == "127.0.0.1" || host == "jarvis.local" || host == "genjarvis.local") return true
        // Never resolve attacker-controlled hostnames: only parse IPv4/IPv6 literals.
        val ipv4Literal = host.matches(Regex("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))
        val ipv6Literal = host.contains(':') && host.matches(Regex("[0-9a-fA-F:.%]+"))
        if (!ipv4Literal && !ipv6Literal) return false
        val ip = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
        return ip.isLoopbackAddress || ip.isSiteLocalAddress || ip.isLinkLocalAddress
    }

    private fun validOrigin(origin: String, hostHeader: String): Boolean {
        val uri = runCatching { java.net.URI(origin) }.getOrNull() ?: return false
        if (uri.scheme != "http" || (uri.port != -1 && uri.port != port)) return false
        val originHost = uri.host?.lowercase() ?: return false
        val allowedHost = hostHeader.trim().let { value ->
            if (value.startsWith("[")) value.substringAfter('[').substringBefore(']').lowercase()
            else if (value.count { it == ':' } == 1) value.substringBefore(':').lowercase()
            else value.lowercase()
        }
        return originHost == allowedHost
    }

    private fun send(client: Socket, status: Int, body: ByteArray, origin: String? = null, type: String = "application/json; charset=utf-8") {
        val reason = when (status) {
            200 -> "OK"; 201 -> "Created"; 204 -> "No Content"; 400 -> "Bad Request"; 401 -> "Unauthorized"
            403 -> "Forbidden"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; 413 -> "Payload Too Large"
            429 -> "Too Many Requests"; else -> "Internal Server Error"
        }
        val headers = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Connection: close\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Content-Security-Policy: default-src 'self'; connect-src 'self' ws:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'; img-src 'self' data:\r\n")
            append("Content-Type: $type\r\n")
            append("Content-Length: ${body.size}\r\n")
            if (origin != null) {
                append("Access-Control-Allow-Origin: $origin\r\n")
                append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
                append("Access-Control-Allow-Headers: Authorization, Content-Type\r\n")
                append("Vary: Origin\r\n")
            }
            append("\r\n")
        }.toByteArray(StandardCharsets.ISO_8859_1)
        val output = client.getOutputStream()
        output.write(headers)
        output.write(body)
        output.flush()
    }

    private fun json(message: String) = JSONObject().put("ok", false).put("message", message).toString().toByteArray()

    private data class Request(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: ByteArray,
        val remote: InetAddress
    )

    companion object {
        private const val TAG = "JarvisHTTP"
        private const val MAX_HEADER = 16 * 1024
        private const val MAX_BODY = 64 * 1024
        private const val MAX_WS_MESSAGE = 64 * 1024
    }
}

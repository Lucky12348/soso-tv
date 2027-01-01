package tv.own.owntv.soso.phone

import androidx.compose.foundation.layout.size
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.filter
import org.koin.android.ext.android.get

/**
 * The small web server behind the phone page. It runs only while the television shows its code.
 *
 * The page itself says nothing about the television. Everything else needs the [code], sent in a header: a page of
 * another site cannot send one, so it can neither read nor change anything. After [MAX_WRONG] wrong codes in a row
 * [onLocked] is called and the server stops.
 */
class PhoneServer(
    private val code: String,
    private val page: () -> ByteArray,
    /** The choices as JSON. */
    private val state: () -> String,
    /** Does what the phone asks for. False when the request makes no sense. */
    private val act: (what: String, fields: Map<String, String>) -> Boolean,
    private val onLinked: () -> Unit = {},
    private val onLocked: () -> Unit = {},
) {
    private val wrong = AtomicInteger(0)
    @Volatile private var socket: ServerSocket? = null
    private var workers: ExecutorService? = null

    /** The port in use: [wanted], or any free one when it is taken. */
    @Synchronized
    fun start(wanted: Int): Int {
        check(socket == null)
        val server = try {
            bind(wanted)
        } catch (_: IOException) {
            bind(0)
        }
        socket = server
        // Few threads and a short queue: a flood of connections is dropped, and the television keeps playing.
        val pool = ThreadPoolExecutor(4, 4, 5, TimeUnit.SECONDS, LinkedBlockingQueue(16)).apply { allowCoreThreadTimeOut(true) }
        workers = pool
        Thread({ accept(server, pool) }, "soso-phone").apply { isDaemon = true }.start()
        return server.localPort
    }

    @Synchronized
    fun stop() {
        runCatching { socket?.close() }
        workers?.shutdown()
    }

    private fun bind(port: Int): ServerSocket {
        val server = ServerSocket()
        try {
            server.reuseAddress = true
            server.bind(InetSocketAddress(port))
            return server
        } catch (e: IOException) {
            server.close()
            throw e
        }
    }

    private fun accept(server: ServerSocket, pool: ExecutorService) {
        while (!server.isClosed) {
            val client = try { server.accept() } catch (_: IOException) { return }
            try {
                pool.execute { client.use { runCatching { serve(it) } } }
            } catch (_: RejectedExecutionException) {
                runCatching { client.close() }
            }
        }
    }

    private fun serve(client: Socket) {
        client.soTimeout = 5_000
        val input = BufferedInputStream(client.getInputStream())
        val request = line(input)?.split(' ') ?: return
        if (request.size < 3) return answer(client, 400)
        val headers = HashMap<String, String>()
        while (true) {
            val text = line(input) ?: return
            if (text.isEmpty()) break
            if (headers.size > 60) return answer(client, 400)
            headers[text.substringBefore(':').trim().lowercase()] = text.substringAfter(':', "").trim()
        }
        val method = request[0]
        val path = request[1].substringBefore('?')
        if (method == "GET" && path == "/") return answer(client, 200, "text/html; charset=utf-8", page())
        if (path != "/state" && !path.startsWith("/do/")) return answer(client, 404)

        val given = headers["x-code"].orEmpty()
        if (given.isEmpty()) return answer(client, 401)
        if (wrong.get() >= MAX_WRONG) return answer(client, 423)
        if (!MessageDigest.isEqual(given.toByteArray(), code.toByteArray())) {
            val locked = wrong.incrementAndGet() >= MAX_WRONG
            answer(client, if (locked) 423 else 401)
            if (locked) { stop(); onLocked() }
            return
        }
        wrong.set(0)
        onLinked()
        if (method == "GET" && path == "/state") return answer(client, 200, JSON, state().toByteArray())
        if (method != "POST" || !path.startsWith("/do/")) return answer(client, 404)
        val length = headers["content-length"]?.toIntOrNull() ?: return answer(client, 400)
        if (length !in 0..MAX_BODY) return answer(client, 413)
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) return
            read += n
        }
        val fields = fields(String(body)) ?: return answer(client, 400)
        if (!act(path.removePrefix("/do/"), fields)) return answer(client, 400)
        answer(client, 200, JSON, state().toByteArray())
    }

    private fun answer(client: Socket, status: Int, type: String = "text/plain", body: ByteArray = ByteArray(0)) {
        val head = "HTTP/1.1 $status \r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nConnection: close\r\n" +
            "Cache-Control: no-store\r\nX-Frame-Options: DENY\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n" +
            "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; form-action 'none'\r\n\r\n"
        client.getOutputStream().apply { write(head.toByteArray()); write(body); flush() }
    }

    private fun line(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0 || out.size() > MAX_LINE) return null
            if (b == '\n'.code) return out.toString("UTF-8").trimEnd('\r')
            out.write(b)
        }
    }

    companion object {
        const val PORT = 8099
        const val MAX_WRONG = 10
        private const val MAX_LINE = 4_096
        private const val MAX_BODY = 8_192
        private const val JSON = "application/json; charset=utf-8"

        /** Null when the text is not a form. */
        internal fun fields(body: String): Map<String, String>? = runCatching {
            body.split('&').filter { it.isNotEmpty() }.associate {
                URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
            }
        }.getOrNull()

        /** `tv.example.com:8080` and a whole playlist address both become `http://tv.example.com:8080`. Null when it is no address. */
        fun serverOf(typed: String): String? {
            val text = typed.trim().let { if ("://" in it) it else "http://$it" }
            val uri = runCatching { java.net.URI(text) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase()
            if (uri.host.isNullOrEmpty() || (scheme != "http" && scheme != "https")) return null
            val path = uri.path.orEmpty().replace(Regex("/(get|player_api|xmltv|panel_api)\\.php$"), "").trimEnd('/')
            return "$scheme://${uri.host}" + (if (uri.port > 0) ":${uri.port}" else "") + path
        }
    }
}

package com.rcj811.ktv

import android.content.Context
import com.example.domain.model.youtube.search.SearchResult
import com.example.domain.repository.SearchRepository
import com.example.util.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Semaphore
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * 手機掃碼點歌。平板自己當小網站，同一個 Wi-Fi 才連得到，資料不經過外面的伺服器。
 * 網址帶隨機通行碼，關掉再開就會換一組。
 */
@Singleton
class RemoteServer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: KtvEngine,
    private val searchProvider: Provider<SearchRepository>
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val slots = Semaphore(12)

    private val _address = MutableStateFlow<String?>(null)
    val address: StateFlow<String?> = _address.asStateFlow()

    private var socket: ServerSocket? = null

    @Volatile
    private var token = ""

    fun start() {
        if (socket != null) return
        val ip = localAddress()
        if (ip == null) {
            engine.say("找不到 Wi-Fi，請先讓平板連上 Wi-Fi")
            return
        }
        scope.launch {
            // 只聽 Wi-Fi 這個位址。
            val server = (8080..8090).firstNotNullOfOrNull { port ->
                runCatching { ServerSocket(port, 20, ip) }.getOrNull()
            }
            withContext(Dispatchers.Main) {
                if (server == null) {
                    engine.say("手機點歌開不起來，請重開 App 再試")
                    return@withContext
                }
                if (socket != null) {
                    server.close()
                    return@withContext
                }
                token = newToken()
                socket = server
                _address.value = "http://${ip.hostAddress}:${server.localPort}/?t=$token"
                scope.launch { listen(server) }
            }
        }
    }

    fun stop() {
        runCatching { socket?.close() }
        socket = null
        token = ""
        _address.value = null
    }

    private fun listen(server: ServerSocket) {
        while (!server.isClosed) {
            val client = runCatching { server.accept() }.getOrNull() ?: break
            if (!slots.tryAcquire()) {
                runCatching { client.close() }
                continue
            }
            scope.launch {
                try {
                    client.use { serve(it) }
                } catch (e: Exception) {
                    Logger.d("remote: ${e.message}")
                } finally {
                    slots.release()
                }
            }
        }
    }

    private class Request(
        val method: String,
        val path: String,
        val params: Map<String, String>,
        val body: String
    )

    private fun serve(client: Socket) {
        client.soTimeout = 10_000
        val request = read(client.getInputStream()) ?: return
        val expected = token
        if (expected.isEmpty() || request.params["t"] != expected) {
            reply(client, 403, "text/plain; charset=utf-8", "通行碼不對，請重新掃描平板上的 QR Code".toByteArray())
            return
        }
        when {
            request.method == "GET" && request.path == "/" -> {
                val page = context.assets.open("remote/index.html").use { it.readBytes() }
                reply(client, 200, "text/html; charset=utf-8", page)
            }
            request.method == "GET" && request.path == "/api/state" ->
                json(client, runBlocking { withContext(Dispatchers.Main) { state() } })
            request.method == "GET" && request.path == "/api/search" -> search(client, request)
            request.method == "POST" && request.path == "/api/do" -> {
                val command = runCatching { JSONObject(request.body) }.getOrNull()
                if (command == null) {
                    reply(client, 400, "text/plain", ByteArray(0))
                } else {
                    json(client, runBlocking {
                        withContext(Dispatchers.Main) {
                            perform(command)
                            state()
                        }
                    })
                }
            }
            else -> reply(client, 404, "text/plain", ByteArray(0))
        }
    }

    private fun search(client: Socket, request: Request) {
        val text = request.params["q"].orEmpty().trim().take(80)
        val kind = SearchKind.entries.find { it.name == request.params["kind"] } ?: SearchKind.KTV
        val result = if (text.isEmpty()) {
            Result.success(emptyList())
        } else {
            runBlocking { searchProvider.get().search(kind.query(text)) }
        }
        val songs = JSONArray()
        result.getOrNull()?.songs()?.forEach { songs.put(it.toJson()) }
        json(client, JSONObject().put("ok", result.isSuccess).put("songs", songs))
    }

    private fun perform(command: JSONObject) {
        when (command.optString("do")) {
            "add", "next" -> {
                val raw = command.optJSONObject("song") ?: return
                val song = runCatching { Song.from(raw) }.getOrNull() ?: return
                if (!VIDEO_ID.matches(song.id)) return
                val clean = song.copy(
                    title = song.title.take(200),
                    singer = song.singer.take(100),
                    thumb = song.thumb?.takeIf { it.startsWith("https://") },
                    by = command.optString("by").trim().take(12)
                )
                if (engine.queue.value.size >= 200) return
                if (command.optString("do") == "add") engine.add(clean) else engine.addNext(clean)
            }
            "skip" -> engine.next()
            "toggle" -> engine.togglePlay()
            "restart" -> engine.restart()
            "key" -> engine.changeKey(command.optInt("step").coerceIn(-1, 1))
            "vocal" -> VocalMode.entries.find { it.name == command.optString("mode") }
                ?.let { engine.setVocal(it) }
        }
    }

    private fun state(): JSONObject {
        val setting = engine.setting.value
        val queue = JSONArray()
        engine.queue.value.forEach { queue.put(it.song.toJson()) }
        return JSONObject()
            .put("current", engine.current.value?.toJson() ?: JSONObject.NULL)
            .put("playing", engine.isPlaying.value)
            .put("key", setting.key)
            .put("vocal", setting.vocal.name)
            .put("vocalSupported", engine.vocalSupported.value)
            .put("queue", queue)
    }

    private fun json(client: Socket, value: JSONObject) =
        reply(client, 200, "application/json; charset=utf-8", value.toString().toByteArray())

    private fun reply(client: Socket, status: Int, type: String, body: ByteArray) {
        val out = client.getOutputStream()
        out.write(
            ("HTTP/1.1 $status ${if (status == 200) "OK" else "Error"}\r\n" +
                "Content-Type: $type\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Referrer-Policy: no-referrer\r\n" +
                "X-Content-Type-Options: nosniff\r\n" +
                "Connection: close\r\n\r\n").toByteArray()
        )
        out.write(body)
        out.flush()
    }

    private fun read(input: InputStream): Request? {
        val head = ByteArrayOutputStream()
        var matched = 0
        while (matched < 4) {
            val b = input.read()
            if (b < 0 || head.size() > 16_384) return null
            head.write(b)
            matched = when {
                b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
        }
        val lines = head.toString("UTF-8").split("\r\n")
        val parts = lines.first().split(" ")
        if (parts.size < 2) return null
        val length = lines.firstOrNull { it.startsWith("content-length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
        if (length !in 0..32_768) return null
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) return null
            read += n
        }
        val params = parts[1].substringAfter('?', "").split('&').filter { '=' in it }.associate {
            it.substringBefore('=') to runCatching {
                URLDecoder.decode(it.substringAfter('='), "UTF-8")
            }.getOrDefault("")
        }
        return Request(parts[0], parts[1].substringBefore('?'), params, String(body, Charsets.UTF_8))
    }

    private fun newToken(): String {
        val letters = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        return (1..8).map { letters[random.nextInt(letters.length)] }.joinToString("")
    }

    private fun localAddress(): InetAddress? {
        val found = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { net -> net.inetAddresses.toList().map { net.name to it } }
                .filter { (_, ip) -> ip is Inet4Address && ip.isSiteLocalAddress }
        }.getOrDefault(emptyList())
        return (found.firstOrNull { it.first.startsWith("wlan") }
            ?: found.firstOrNull { it.first.startsWith("ap") || it.first.startsWith("eth") })?.second
    }

    private companion object {
        /** 上游的影片編號可能是 11 碼，也可能是完整網址。 */
        val VIDEO_ID = Regex("(https://(www\\.|m\\.)?youtube\\.com/watch\\?v=)?[A-Za-z0-9_-]{11}")
    }
}

/** 搜尋結果只留下真的能唱的影片，去掉直播和短片。 */
fun List<SearchResult>.songs(): List<Song> = mapNotNull { result ->
    (result as? SearchResult.VideoResult)?.video
        ?.takeIf { it.duration > 45 && !it.shortFormContent }
        ?.let { Song.from(it) }
}

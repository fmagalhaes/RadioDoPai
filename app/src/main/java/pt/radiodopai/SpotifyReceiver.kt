package pt.radiodopai

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import pt.radiodopai.spotify.DnsBridge

internal const val SPOTIFY_NAME = "Radio do Pai - Pioneer N-30"

data class SpotifyUiState(
    val supported: Boolean = false,
    val configured: Boolean = false,
    val active: Boolean = false,
    val paired: Boolean = false,
    val status: String = "Spotify Connect · experimental",
    val quality: String = "",
    val track: TrackInfo? = null
)

internal class SpotifyReceiver(
    private val context: Context,
    val audio: SpotifyLiveSource,
    private val allowLossy: Boolean,
    private val update: ((SpotifyUiState) -> SpotifyUiState) -> Unit,
    private val onEnded: () -> Unit
) : AutoCloseable {
    private val runtime = SpotifyRuntime(context)
    private val closed = AtomicBoolean(false)
    private val http = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).build()
    private val nsd = context.getSystemService(NsdManager::class.java)!!
    private val fifo = File(runtime.home, "pcm.fifo")
    @Volatile private var process: Process? = null
    @Volatile private var socket: WebSocket? = null
    @Volatile private var dns: DnsBridge? = null
    @Volatile private var acceptAudio = false
    @Volatile private var sourceBits = 0
    private var registration: NsdManager.RegistrationListener? = null

    fun start(key: String) {
        runtime.prepare(::status) { !closed.get() }
        check(!closed.get())
        val resolver = synchronized(this) {
            check(!closed.get())
            DnsBridge(File(runtime.home, "dns.txt")).also { dns = it }
        }
        if (key.isNotBlank()) {
            require(key.length <= 4096 && key.all { it.code in 33..126 }) { "A chave Spotify é inválida." }
            val setup = synchronized(this) {
                check(!closed.get())
                runtime.command("setup-api-key", "--data-dir", runtime.data.absolutePath, dns = resolver)
                    .redirectOutput(File(runtime.home, "setup.log")).start().also { process = it }
            }
            setup.outputStream.bufferedWriter().use { it.write(key + "\n") }
            if (!setup.waitFor(15, TimeUnit.SECONDS) || setup.exitValue() != 0) {
                setup.destroyForcibly()
                error("Não consegui guardar a chave Spotify.")
            }
            File(runtime.home, "setup.log").delete()
        }
        require(runtime.configured) { "Introduz a chave pessoal do Spotify Soloist." }
        update { it.copy(configured = true) }
        check(!closed.get())
        val descriptor = synchronized(this) {
            check(!closed.get())
            fifo.delete()
            Os.mkfifo(fifo.absolutePath, 0x180)
            Os.open(fifo.absolutePath, OsConstants.O_RDWR or OsConstants.O_NONBLOCK, 0)
        }
        thread(name = "spotify-pcm", isDaemon = true) { readPcm(descriptor) }
        val port = File(runtime.data, "ws.port")
        port.delete()
        val command = runtime.command(
            "-n", SPOTIFY_NAME, "--data-dir", runtime.data.absolutePath,
            "--cache-dir", File(context.cacheDir, "spotify").absolutePath, "--cache-size", "100",
            "--ws", "127.0.0.1:0", "--initial-volume", "100",
            "--volume-normalization", "off", "--integrator-name", "radiodopai", "--verbose", dns = resolver
        )
        command.environment()["SQUARE_PCM_FIFO"] = fifo.absolutePath
        command.environment()["SQUARE_XFADE_MS"] = "0"
        command.environment()["SQUARE_XFADE_MAX_MS"] = "0"
        val child = synchronized(this) {
            check(!closed.get())
            command.start().also { process = it }
        }
        status("A iniciar Spotify Connect…")
        thread(name = "spotify-events", isDaemon = true) { connectControl(port, child) }
        thread(name = "spotify-process", isDaemon = true) {
            try {
                child.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { raw ->
                        if (!closed.get()) {
                            val line = raw.replace(Regex("\\u001B\\[[0-9;]*m"), "")
                            Regex("ZeroConf service on port (\\d+) path (\\S+)").find(line)?.let {
                                announce(it.groupValues[1].toInt(), it.groupValues[2])
                            }
                            if (line.contains("CURL error: 6")) status("Não consegui resolver o endereço do Spotify. Verifica a ligação à Internet.")
                        }
                    }
                }
                val code = child.waitFor()
                if (!closed.get()) status("Spotify Soloist terminou (código $code). Volta a ativá-lo.")
            } catch (_: Exception) {
                if (!closed.get()) status("A ligação ao Spotify terminou.")
            } finally {
                if (!closed.get()) onEnded()
            }
        }
    }

    private fun status(message: String) {
        if (!closed.get()) update { it.copy(status = message) }
    }

    @Synchronized
    private fun announce(port: Int, path: String) {
        if (closed.get() || port !in 1..65535 || !path.startsWith('/')) return
        registration?.let { runCatching { nsd.unregisterService(it) } }
        val service = NsdServiceInfo().apply {
            serviceName = SPOTIFY_NAME
            serviceType = "_spotify-connect._tcp"
            setPort(port)
            setAttribute("CPath", path)
            setAttribute("VERSION", "1.0")
            setAttribute("Stack", "SP")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = status("Disponível no Spotify · escolhe $SPOTIFY_NAME.")
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) = status("Não consegui anunciar Spotify Connect na rede.")
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
        }
        registration = listener
        runCatching { nsd.registerService(service, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure {
            status("Não consegui anunciar Spotify Connect na rede.")
        }
    }

    private fun connectControl(file: File, child: Process) {
        val deadline = System.nanoTime() + 20_000_000_000L
        while (!closed.get() && child.isAlive && System.nanoTime() < deadline) {
            val port = runCatching { file.readText().trim().toInt() }.getOrNull()
            if (port != null && port in 1..65535) {
                synchronized(this) {
                    if (closed.get()) return
                    socket = http.newWebSocket(
                        Request.Builder().url("ws://127.0.0.1:$port/").build(),
                        object : WebSocketListener() {
                            override fun onOpen(webSocket: WebSocket, response: Response) {
                                webSocket.send("""{"type":"command","command":"get_auth_state"}""")
                            }
                            override fun onMessage(webSocket: WebSocket, text: String) {
                                if (!closed.get()) runCatching { event(JSONObject(text), webSocket) }
                            }
                            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                                if (!closed.get()) {
                                    acceptAudio = false
                                    audio.reset()
                                    status("A ligação de controlo do Spotify terminou. Volta a ativar.")
                                    onEnded()
                                }
                            }
                            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                                if (!closed.get()) {
                                    acceptAudio = false
                                    audio.reset()
                                    status("A ligação de controlo do Spotify terminou. Volta a ativar.")
                                    onEnded()
                                }
                            }
                        }
                    )
                }
                return
            }
            Thread.sleep(100)
        }
        if (!closed.get()) {
            status("O Spotify não disponibilizou o controlo local.")
            onEnded()
        }
    }

    private fun event(json: JSONObject, webSocket: WebSocket) {
        when (json.optString("type")) {
            "auth_state" -> {
                val paired = json.optBoolean("logged_in")
                if (!paired || !json.optBoolean("is_active")) {
                    acceptAudio = false
                    audio.reset()
                }
                update { it.copy(paired = paired) }
                if (paired) webSocket.send("""{"type":"command","command":"get_state"}""")
            }
            "device_changed" -> if (!json.optBoolean("is_active")) {
                acceptAudio = false
                audio.reset()
            }
            "playback_changed" -> if (json.optString("status") != "playing") {
                acceptAudio = false
                audio.reset()
            }
            "playback_state" -> {
                val quality = json.optJSONObject("audio_quality")
                val tier = quality?.optString("tier") ?: "unknown"
                val bits = quality?.optInt("source_bit_depth") ?: 0
                val playing = json.optString("status") == "playing"
                val active = json.optBoolean("is_active")
                val lossless = tier == "lossless" && bits in 16..24
                val permitted = lossless || (allowLossy && tier in setOf("low", "normal", "high", "very_high"))
                val newAccept = playing && active && permitted
                if (acceptAudio && !newAccept) audio.reset()
                sourceBits = bits
                acceptAudio = newAccept
                val item = json.optJSONObject("item")?.optJSONObject("decorations")
                val title = item?.optJSONObject("identity")?.optString("name").orEmpty()
                val creators = item?.optJSONArray("creators")
                val artist = (0 until (creators?.length() ?: 0)).mapNotNull { i ->
                    creators?.optJSONObject(i)?.optJSONObject("entity")?.optJSONObject("decorations")?.optJSONObject("identity")?.optString("name")
                }.joinToString(", ")
                val album = item?.optJSONObject("parent")?.optJSONObject("entity")?.optJSONObject("decorations")?.optJSONObject("identity")?.optString("name").orEmpty()
                val covers = item?.optJSONObject("visual_identity")?.optJSONArray("cover")
                val cover = (0 until (covers?.length() ?: 0)).mapNotNull { i ->
                    covers?.optJSONObject(i)?.optString("url")?.takeIf { it.startsWith("https://i.scdn.co/image/") }
                }.firstOrNull()
                val track = title.takeIf { it.isNotBlank() }?.let { TrackInfo(it, artist, album, cover) }
                audio.track = track
                val label = when {
                    lossless -> "Sem perdas · $bits bits"
                    tier == "lossless" || tier == "unknown" -> "A confirmar qualidade da fonte"
                    else -> "Fonte com perdas · $tier"
                }
                val message = when {
                    !active -> "Escolhe $SPOTIFY_NAME no Spotify."
                    !playing -> "Spotify em pausa ou à espera de música."
                    !permitted -> "Seleciona qualidade sem perdas no Spotify, ou autoriza áudio com perdas."
                    else -> "Spotify ativo · $label"
                }
                update { it.copy(quality = label, track = track, status = message) }
            }
        }
    }

    private fun readPcm(fd: FileDescriptor) {
        var encoding = 0
        var paused = false
        try {
            val header = ByteArray(12)
            while (readFully(fd, header)) {
                val fields = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                require(fields.int == 0x43505153)
                val type = fields.get().toInt().toChar()
                val size = fields.getInt(8)
                require(size in 0..1048576)
                val payload = ByteArray(size)
                if (!readFully(fd, payload)) break
                when (type) {
                    'H' -> {
                        require(size == 12)
                        val format = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
                        val rate = format.int
                        val channels = format.int
                        encoding = format.int
                        require(rate == 44100 && channels == 2 && encoding in 1..2) { "Formato PCM Spotify incompatível." }
                        paused = false
                    }
                    'A' -> if (acceptAudio && !paused && encoding != 0) {
                        if (sourceBits > 16 && encoding == 1) {
                            acceptAudio = false
                            audio.reset()
                            status("O motor reduziu a profundidade do áudio Spotify. Reprodução interrompida.")
                        } else {
                            audio.push(payload, encoding)
                        }
                    }
                    'F' -> audio.reset()
                    'P' -> {
                        paused = true
                        audio.reset()
                    }
                    'R' -> paused = false
                }
            }
        } catch (_: Exception) {
            if (!closed.get()) {
                status("Não consegui receber o áudio PCM Spotify.")
                onEnded()
            }
        } finally {
            runCatching { Os.close(fd) }
        }
    }

    private fun readFully(fd: FileDescriptor, bytes: ByteArray): Boolean {
        var offset = 0
        while (!closed.get() && offset < bytes.size) {
            try {
                val read = Os.read(fd, bytes, offset, bytes.size - offset)
                if (read > 0) offset += read else Thread.sleep(20)
            } catch (e: ErrnoException) {
                if (e.errno != OsConstants.EAGAIN) throw e
                Thread.sleep(20)
            }
        }
        return !closed.get() && offset == bytes.size
    }

    @Synchronized
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runtime.cancelDownload()
        acceptAudio = false
        audio.close()
        socket?.cancel()
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
        registration?.let { runCatching { nsd.unregisterService(it) } }
        registration = null
        process?.let { child ->
            runCatching { child.destroy() }
            if (runCatching { child.waitFor(3, TimeUnit.SECONDS) }.getOrDefault(false).not()) child.destroyForcibly()
        }
        runCatching { dns?.close() }
        fifo.delete()
    }
}

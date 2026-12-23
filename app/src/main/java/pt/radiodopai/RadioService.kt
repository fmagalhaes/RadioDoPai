package pt.radiodopai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.SystemClock
import java.net.Inet4Address
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val PLAY = "pt.radiodopai.PLAY"
internal const val SWITCH = "pt.radiodopai.SWITCH"
const val MANUAL = "pt.radiodopai.MANUAL"
const val INTERNET_RADIO = "pt.radiodopai.INTERNET_RADIO"
internal const val SPOTIFY_START = "pt.radiodopai.SPOTIFY_START"
internal const val SPOTIFY_STOP = "pt.radiodopai.SPOTIFY_STOP"
const val END = "pt.radiodopai.END"
const val PREFS = "radio"
const val HINT = "No comando, escolhe MUSIC SERVER › Radio do Pai Android."

class RadioService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: Session? = null
    private var sessionJob: Job? = null
    private val channel = "radio"
    private val notice = 41
    private val cmgr by lazy { getSystemService(ConnectivityManager::class.java)!! }
    private val nm by lazy { getSystemService(NotificationManager::class.java)!! }

    private data class Command(val mode: String?, val station: Station)
    private data class SpotifyCommand(val key: String, val allowLossy: Boolean, val generation: Long = 0, val enabled: Boolean = true, val stoppedStatus: String? = null)

    private fun notification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(this, 2, Intent(this, RadioService::class.java).setAction(END), flags)
        return Notification.Builder(this, channel).setSmallIcon(R.drawable.ondas)
            .setContentTitle("Rádio do Pai  ·  Pioneer N-30").setContentText(RadioSharing.state.value.status)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Parar", stop).build()).build()
    }

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == END || intent == null) {
            finishRadio("Rádio parada.")
            return START_NOT_STICKY
        }
        if (intent.action == SPOTIFY_STOP) {
            session?.stopSpotify() ?: stopSelf(startId)
            return START_NOT_STICKY
        }
        val spotify = if (intent.action == SPOTIFY_START) {
            SpotifyCommand(intent.getStringExtra("spotifyKey").orEmpty(), intent.getBooleanExtra("spotifyAllowLossy", false))
        } else {
            null
        }

        // A selection change must not revive a stopped or manual-only session.
        if (intent.action == SWITCH && (session == null || !RadioSharing.state.value.directPlayback)) {
            if (session == null) stopSelf(startId)
            return START_NOT_STICKY
        }

        val formatPath = intent.getStringExtra("formatPath")
        val station = if (formatPath != null) {
            allStreams().find { it.path == formatPath } ?: run {
                if (session == null) stopSelf(startId)
                return START_NOT_STICKY
            }
        } else {
            stations.getOrElse(intent.getIntExtra("index", 0)) { stations.first() }
        }
        val command = Command(if (intent.action == SWITCH) PLAY else intent.action, station)
        session?.let {
            if (spotify != null) {
                it.startSpotify(spotify)
            } else {
                if (command.mode != INTERNET_RADIO) RadioSharing.update { state -> state.copy(directPlayback = command.mode == PLAY) }
                it.submit(command)
            }
            return START_NOT_STICKY
        }

        RadioSharing.update { SharingState(status = "A iniciar a rádio…", active = true, directPlayback = command.mode == PLAY) }
        nm.createNotificationChannel(NotificationChannel(channel, "Rádio no Pioneer", NotificationManager.IMPORTANCE_LOW))
        try {
            startForeground(notice, notification())
        } catch (_: Exception) {
            finishRadio("Liga-te ao Wi-Fi de casa, sem VPN, e verifica as permissões.")
            return START_NOT_STICKY
        }

        val next = Session()
        session = next
        if (spotify != null) next.startSpotify(spotify) else next.submit(command)
        val previous = sessionJob
        sessionJob = scope.launch {
            withContext(NonCancellable) { previous?.join() }
            ensureActive()
            next.run()
        }
        return START_NOT_STICKY
    }

    private fun finishRadio(message: String) {
        session = null
        sessionJob?.cancel()
        val runtime = SpotifyRuntime(this)
        RadioSharing.update { SharingState(status = message, spotify = SpotifyUiState(supported = runtime.supported, configured = runtime.configured)) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (session != null) {
            session = null
            RadioSharing.update { SharingState(status = "Rádio parada.") }
        }
        scope.cancel()
        super.onDestroy()
    }

    private inner class Session {
        private val commands = Channel<Command>(Channel.CONFLATED)
        private val internetCommands = Channel<Unit>(Channel.CONFLATED)
        private val spotifyCommands = Channel<SpotifyCommand>(Channel.CONFLATED)
        @Volatile private var spotifyReceiver: SpotifyReceiver? = null
        private var spotifyDirect: Job? = null
        private var spotifyGeneration = 0L
        private var lastUse = SystemClock.elapsedRealtime()
        private var lastTransmission = lastUse
        private var lastPlayback = 0L
        private var net: Network? = null
        private var ip: Inet4Address? = null
        private var multicast: WifiManager.MulticastLock? = null
        private var cpu: PowerManager.WakeLock? = null
        private var wifi: WifiManager.WifiLock? = null
        private var watching = false
        private var requestedPath: String? = null
        private val listener = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                scope.launch {
                    if (session === this@Session && net == network) {
                        finishRadio("A ligação Wi-Fi terminou. Volta a ligar-te em casa.")
                    }
                }
            }

            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
                scope.launch {
                    if (session === this@Session && net == network && lp.linkAddresses.none { it.address == ip }) {
                        finishRadio("O endereço Wi-Fi mudou. Volta a iniciar a rádio.")
                    }
                }
            }
        }

        fun submit(command: Command) {
            if (command.mode == INTERNET_RADIO) {
                lastUse = SystemClock.elapsedRealtime()
                if (RadioSharing.state.value.internetRadioAddress.isEmpty()) {
                    RadioSharing.update { it.copy(internetRadioStatus = "A iniciar Internet Radio…") }
                    internetCommands.trySend(Unit)
                }
                return
            }
            if (command.mode == PLAY && RadioSharing.state.value.spotify.active) stopSpotify()
            requestedPath = command.station.path.takeIf { command.mode == PLAY }
            RadioSharing.update { it.copy(playback = null) }
            lastUse = SystemClock.elapsedRealtime()
            commands.trySend(command)
        }

        fun startSpotify(command: SpotifyCommand) {
            spotifyGeneration++
            spotifyDirect?.cancel()
            lastUse = SystemClock.elapsedRealtime()
            requestedPath = null
            RadioSharing.update { it.copy(directPlayback = false, spotify = it.spotify.copy(active = true, status = "A iniciar Spotify Connect…")) }
            spotifyCommands.trySend(command.copy(generation = spotifyGeneration))
        }

        fun stopSpotify(message: String? = "Spotify parado.") {
            spotifyGeneration++
            RadioSharing.update {
                it.copy(
                    spotify = it.spotify.copy(active = false, paired = false, status = message ?: it.spotify.status, track = null, quality = ""),
                    playback = it.playback?.takeUnless { playback -> playback.streamPath == spotifyStation.path }
                )
            }
            spotifyDirect?.cancel()
            spotifyReceiver?.let { receiver -> scope.launch(Dispatchers.IO) { receiver.close() } }
            spotifyCommands.trySend(SpotifyCommand("", false, generation = spotifyGeneration, enabled = false, stoppedStatus = message))
        }

        private fun status(message: String) {
            if (session !== this) return
            if (message.startsWith("A enviar") || message.startsWith("Teste enviado")) {
                lastUse = SystemClock.elapsedRealtime()
                lastTransmission = lastUse
            } else if (message.startsWith("Pedido enviado")) {
                lastTransmission = SystemClock.elapsedRealtime()
            }
            if (RadioSharing.state.value.status != message) {
                RadioSharing.update { it.copy(status = message) }
                runCatching { nm.notify(notice, notification()) }
            }
        }

        private suspend fun watchIdle() {
            while (true) {
                delay(10000)
                val elapsed = SystemClock.elapsedRealtime() - lastUse
                if (elapsed >= 15 * 60000L) {
                    finishRadio("A partilha terminou após 15 minutos sem utilização.")
                    return
                }
                val status = RadioSharing.state.value.status
                if (SystemClock.elapsedRealtime() - lastPlayback > 20000L && RadioSharing.state.value.playback != null) {
                    RadioSharing.update { it.copy(playback = null) }
                }
                if (SystemClock.elapsedRealtime() - lastTransmission > 20000L && (status.startsWith("A enviar") || status.startsWith("Pedido enviado"))) {
                    RadioSharing.update { it.copy(directPlayback = false, playback = null) }
                    status("Sem transmissão. $HINT")
                }
            }
        }

        private fun prepareNetwork(): Int {
            val network = cmgr.activeNetwork ?: error("Wi-Fi")
            val cap = cmgr.getNetworkCapabilities(network) ?: error("Wi-Fi")
            require(cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
            val addr = cmgr.getLinkProperties(network)?.linkAddresses?.firstOrNull {
                it.address is Inet4Address && it.address.isSiteLocalAddress
            } ?: error("Wi-Fi")
            net = network
            ip = addr.address as Inet4Address
            cmgr.registerDefaultNetworkCallback(listener)
            watching = true
            val manager = applicationContext.getSystemService(WifiManager::class.java)!!
            multicast = manager.createMulticastLock("RadioDoPai:upnp").also { it.acquire() }
            @Suppress("DEPRECATION")
            wifi = manager.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "RadioDoPai:wifi").also { it.acquire() }
            cpu = getSystemService(PowerManager::class.java)!!.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RadioDoPai:audio").also { it.acquire() }
            return addr.prefixLength
        }

        suspend fun run(): Unit = coroutineScope {
            var server: MediaServer? = null
            try {
                val bits = try {
                    prepareNetwork()
                } catch (_: Exception) {
                    finishRadio("Liga-te ao Wi-Fi de casa, sem VPN, e verifica as permissões.")
                    return@coroutineScope
                }
                withContext(Dispatchers.IO) {
                    fun asset(id: Int) = resources.openRawResource(id).use { it.readBytes() }
                    val pages = mapOf(
                        "/device.xml" to String(asset(R.raw.device)),
                        "/ContentDirectory.xml" to String(asset(R.raw.contentdirectory)),
                        "/ConnectionManager.xml" to String(asset(R.raw.connectionmanager))
                    )
                    val prefs = getSharedPreferences(PREFS, 0)
                    val uid = prefs.getString("id", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }
                    server = MediaServer(
                        requireNotNull(ip),
                        bits,
                        "uuid:$uid",
                        pages,
                        asset(R.raw.teste),
                        update = { message -> scope.launch { status(message) } },
                        onPlayback = { playback ->
                            scope.launch {
                                if (session === this@Session && (!RadioSharing.state.value.directPlayback || requestedPath == null || requestedPath == playback.streamPath)) {
                                    lastPlayback = SystemClock.elapsedRealtime()
                                    RadioSharing.update { it.copy(playback = playback) }
                                }
                            }
                        }
                    )
                    requireNotNull(server).start()
                }
                RadioSharing.update { it.copy(detail = "Wi-Fi  ·  ${ip?.hostAddress}") }
                status(HINT)
                launch { watchIdle() }
                launch {
                    for (request in internetCommands) enableInternetRadio(requireNotNull(server))
                }
                launch {
                    commands.receiveAsFlow().collectLatest { command ->
                        execute(command, requireNotNull(server))
                    }
                }
                launch {
                    spotifyCommands.receiveAsFlow().collectLatest { command ->
                        if (command.enabled) {
                            runSpotify(command, requireNotNull(server))
                        } else {
                            RadioSharing.update { it.copy(spotify = it.spotify.copy(active = false, paired = false, status = command.stoppedStatus ?: it.spotify.status, track = null, quality = "")) }
                        }
                    }
                }
                awaitCancellation()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (session === this@Session) finishRadio("Não consegui iniciar a partilha Wi-Fi. Volta a tentar.")
            } finally {
                commands.close()
                internetCommands.close()
                spotifyCommands.close()
                if (watching) runCatching { cmgr.unregisterNetworkCallback(listener) }
                withContext(NonCancellable + Dispatchers.IO) {
                    try {
                        server?.close()
                    } finally {
                        cpu?.let { if (it.isHeld) it.release() }
                        multicast?.let { if (it.isHeld) it.release() }
                        wifi?.let { if (it.isHeld) it.release() }
                    }
                }
            }
        }

        private suspend fun runSpotify(command: SpotifyCommand, server: MediaServer) {
            lateinit var source: SpotifyLiveSource
            source = SpotifyLiveSource {
                scope.launch {
                    if (session === this@Session && spotifyReceiver?.audio === source && spotifyGeneration == command.generation) {
                        lastUse = SystemClock.elapsedRealtime()
                        spotifyDirect?.cancel()
                        spotifyDirect = scope.launch { playSpotify(server, source, command.generation) }
                    }
                }
            }
            lateinit var receiver: SpotifyReceiver
            receiver = SpotifyReceiver(
                this@RadioService,
                source,
                command.allowLossy,
                update = { transform ->
                    scope.launch {
                        if (session === this@Session && spotifyReceiver === receiver && spotifyGeneration == command.generation) {
                            RadioSharing.update { it.copy(spotify = transform(it.spotify)) }
                        }
                    }
                },
                onEnded = {
                    scope.launch {
                        if (spotifyReceiver === receiver && spotifyGeneration == command.generation) stopSpotify(null)
                    }
                }
            )
            spotifyReceiver = receiver
            try {
                RadioSharing.update { it.copy(spotify = it.spotify.copy(active = true, status = "A instalar Spotify Soloist…")) }
                server.setSpotifySource(source)
                withContext(Dispatchers.IO) { receiver.start(command.key) }
                awaitCancellation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (session === this &&
                    spotifyGeneration == command.generation
                ) {
                    RadioSharing.update { it.copy(spotify = it.spotify.copy(status = e.message ?: "Não consegui iniciar Spotify Connect.")) }
                }
            } finally {
                spotifyDirect?.cancel()
                spotifyReceiver = null
                withContext(NonCancellable + Dispatchers.IO) {
                    server.setSpotifySource(null)
                    receiver.close()
                }
                if (session === this && spotifyGeneration == command.generation) {
                    RadioSharing.update {
                        it.copy(
                            spotify = it.spotify.copy(active = false, paired = false, quality = "", track = null),
                            playback = it.playback?.takeUnless { playback -> playback.streamPath == spotifyStation.path }
                        )
                    }
                }
            }
        }

        private suspend fun playSpotify(server: MediaServer, source: SpotifyLiveSource, generation: Long) {
            try {
                if (source.hasReceiver) return
                val player = withContext(Dispatchers.IO) { Player.find(server) { ensureActive() } }
                if (spotifyReceiver?.audio !== source || source.hasReceiver || spotifyGeneration != generation) return
                if (player == null) {
                    status("Spotify pronto. No comando, escolhe MUSIC SERVER › Radio do Pai Android › Spotify.")
                } else {
                    withContext(Dispatchers.IO) { player.play(spotifyStation, server.catalog) { ensureActive() } }
                    status("Pedido enviado · Spotify FLAC")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status("O N-30 não aceitou o Spotify. Usa MUSIC SERVER › Radio do Pai Android › Spotify.")
            }
        }

        private suspend fun enableInternetRadio(server: MediaServer) {
            try {
                val port = withContext(Dispatchers.IO) {
                    val prefs = getSharedPreferences(PREFS, 0)
                    val token = prefs.getString("vtunerToken", null) ?: UUID.randomUUID().toString()
                        .replace("-", "").take(16).uppercase().also { prefs.edit().putString("vtunerToken", it).apply() }
                    server.enableInternetRadio(
                        INTERNET_RADIO_PORT,
                        token,
                        prefs.getStringSet("vtunerBookmarks", emptySet()).orEmpty().toSet(),
                        saveBookmarks = { saved -> check(prefs.edit().putStringSet("vtunerBookmarks", saved).commit()) },
                        favoritePaths = prefs::favoritePaths,
                        browser = PioneerRadioBrowser(prefs),
                        decoder = AndroidFlacPcmDecoder,
                        onInternetStream = {
                            scope.launch {
                                if (session === this@Session) {
                                    requestedPath = null
                                    RadioSharing.update { it.copy(directPlayback = false) }
                                }
                            }
                        },
                        onBrowse = {
                            scope.launch {
                                if (session === this@Session) {
                                    lastUse = SystemClock.elapsedRealtime()
                                    RadioSharing.update { it.copy(internetRadioStatus = "Pedido Internet Radio recebido.", catalogSize = stations.size) }
                                }
                            }
                        }
                    )
                }
                if (session === this) {
                    RadioSharing.update { it.copy(internetRadioAddress = "${ip?.hostAddress}:$port", internetRadioStatus = "Internet Radio ativo. Configura o proxy no Pioneer.") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (session === this) RadioSharing.update { it.copy(internetRadioStatus = "Não consegui abrir a porta $INTERNET_RADIO_PORT. Volta a tentar.") }
            }
        }

        private suspend fun execute(command: Command, server: MediaServer) {
            RadioSharing.update { it.copy(directPlayback = command.mode == PLAY) }
            if (command.mode != PLAY) {
                status(HINT)
                return
            }
            status("A procurar o Pioneer N-30…")
            val player = try {
                withContext(Dispatchers.IO) { Player.find(server) { ensureActive() } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (player == null) {
                RadioSharing.update { it.copy(directPlayback = false) }
                status("Sem controlo direto. $HINT")
                return
            }
            status("Pedido enviado · ${command.station.label}")
            try {
                withContext(Dispatchers.IO) { player.play(command.station, server.catalog) { ensureActive() } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                RadioSharing.update { it.copy(directPlayback = false) }
                status("O N-30 não aceitou o comando. $HINT")
            }
        }
    }
}

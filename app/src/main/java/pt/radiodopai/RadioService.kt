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
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import java.net.Inet4Address
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

const val PLAY = "pt.radiodopai.PLAY"
const val MANUAL = "pt.radiodopai.MANUAL"
const val END = "pt.radiodopai.END"
const val PREFS = "radio"
const val HINT = "No comando, escolhe MUSIC SERVER › Radio do Pai Android."

object State {
    @Volatile
    var status = "Liga o N-30 e usa a rede Wi-Fi de casa."
    @Volatile
    var active = false
    @Volatile
    var detail = ""
}

class RadioService : Service() {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val generation = AtomicInteger()
    private val channel = "radio"
    private val notice = 41
    @Volatile
    private var net: Network? = null
    @Volatile
    private var srv: MediaServer? = null
    private var multicast: WifiManager.MulticastLock? = null
    private var cpu: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private val cmgr by lazy { getSystemService(ConnectivityManager::class.java)!! }
    private val nm by lazy { getSystemService(NotificationManager::class.java)!! }
    private var watching = false
    private var ended = false
    private var lastUse = 0L
    private val idle = object : Runnable {
        override fun run() {
            if (ended) return
            val elapsed = SystemClock.elapsedRealtime() - lastUse
            if (elapsed >= 15 * 60000L) {
                finishRadio("A partilha terminou após 15 minutos sem transmissão.")
                return
            }
            if (elapsed > 20000L && (State.status.startsWith("A enviar") || State.status.startsWith("Pedido enviado"))) {
                status("Sem transmissão. $HINT")
            }
            main.postDelayed(this, 10000)
        }
    }
    private val listener = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
            main.post { if (net == network && !ended) finishRadio("A ligação Wi-Fi terminou. Volta a ligar-te em casa.") }
        }

        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
            main.post {
                if (net == network && !ended && srv?.ip?.let { ip -> lp.linkAddresses.none { it.address == ip } } == true) {
                    finishRadio("O endereço Wi-Fi mudou. Volta a iniciar a rádio.")
                }
            }
        }
    }

    private fun notification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(this, 2, Intent(this, RadioService::class.java).setAction(END), flags)
        return Notification.Builder(this, channel).setSmallIcon(R.drawable.ondas)
            .setContentTitle("Rádio do Pai  ·  Pioneer N-30").setContentText(State.status)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Parar", stop).build()).build()
    }

    private fun status(msg: String) {
        main.post {
            if (!ended && msg.startsWith("A enviar")) lastUse = SystemClock.elapsedRealtime()
            if (!ended && State.status != msg) {
                State.status = msg
                runCatching { nm.notify(notice, notification()) }
            }
        }
    }

    override fun onBind(i: Intent?) = null
    private fun prepare() {
        val network = cmgr.activeNetwork ?: error("Wi-Fi")
        val cap = cmgr.getNetworkCapabilities(network) ?: error("Wi-Fi")
        require(cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
        val addr = cmgr.getLinkProperties(network)?.linkAddresses?.firstOrNull {
            it.address is Inet4Address && it.address.isSiteLocalAddress
        } ?: error("Wi-Fi")
        net = network
        cmgr.registerDefaultNetworkCallback(listener)
        watching = true
        val manager = applicationContext.getSystemService(WifiManager::class.java)!!
        multicast = manager.createMulticastLock("RadioDoPai:upnp").also { it.acquire() }
        @Suppress("DEPRECATION")
        wifi = manager.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "RadioDoPai:wifi").also { it.acquire() }
        cpu = getSystemService(PowerManager::class.java)!!.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RadioDoPai:audio").also { it.acquire() }
        fun asset(id: Int) = resources.openRawResource(id).use { it.readBytes() }
        val pages = mapOf(
            "/device.xml" to String(asset(R.raw.device)),
            "/ContentDirectory.xml" to String(asset(R.raw.contentdirectory)),
            "/ConnectionManager.xml" to String(asset(R.raw.connectionmanager))
        )
        val prefs = getSharedPreferences(PREFS, 0)
        val uid = prefs.getString("id", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }
        worker.submit {
            try {
                val service = MediaServer(addr.address, addr.prefixLength, "uuid:$uid", pages, asset(R.raw.teste), ::status)
                srv = service
                service.start()
                main.post { if (!ended) State.detail = "Wi-Fi  ·  ${addr.address.hostAddress}" }
            } catch (_: Exception) {
                main.post { if (!ended) finishRadio("Não consegui iniciar a partilha Wi-Fi. Volta a tentar.") }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == END || intent == null) {
            finishRadio("Rádio parada.")
            return START_NOT_STICKY
        }
        lastUse = SystemClock.elapsedRealtime()
        if (!State.active) {
            ended = false
            State.active = true
            State.status = "A iniciar a rádio…"
            nm.createNotificationChannel(NotificationChannel(channel, "Rádio no Pioneer", NotificationManager.IMPORTANCE_LOW))
            try {
                startForeground(notice, notification())
                prepare()
                main.postDelayed(idle, 10000)
            } catch (_: Exception) {
                finishRadio("Liga-te ao Wi-Fi de casa, sem VPN, e verifica as permissões.")
                return START_NOT_STICKY
            }
        }
        val ticket = generation.incrementAndGet()
        val mode = intent.action
        val canonical = stations.getOrElse(intent.getIntExtra("index", 0)) { stations.first() }
        val st = stationFormats(canonical).find { it.path == intent.getStringExtra("formatPath") } ?: canonical
        worker.submit {
            val service = srv ?: return@submit
            if (ticket != generation.get()) return@submit
            if (mode != PLAY) {
                status(HINT)
                return@submit
            }
            status("A procurar o Pioneer N-30…")
            val player = runCatching { Player.find(service) }.getOrNull()
            if (generation.get() != ticket) return@submit
            if (player == null) {
                status("Sem controlo direto. $HINT")
                return@submit
            }
            status("Pedido enviado · ${st.label}")
            try {
                player.play(st, service.catalog)
            } catch (_: Exception) {
                if (ticket == generation.get()) status("O N-30 não aceitou o comando. $HINT")
            }
        }
        return START_NOT_STICKY
    }

    private fun finishRadio(message: String) {
        if (ended) return
        ended = true
        generation.incrementAndGet()
        State.status = message
        State.detail = ""
        State.active = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        ended = true
        generation.incrementAndGet()
        State.active = false
        State.detail = ""
        if (watching) runCatching { cmgr.unregisterNetworkCallback(listener) }
        main.removeCallbacks(idle)
        worker.execute { srv?.close() }
        worker.shutdown()
        cpu?.let { if (it.isHeld) it.release() }
        multicast?.let { if (it.isHeld) it.release() }
        wifi?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}

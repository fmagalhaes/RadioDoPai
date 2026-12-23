package pt.radiodopai

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Local development test, enabled only by staging a private Soloist key. */
@RunWith(AndroidJUnit4::class)
class SpotifyIntegrationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun integratedReceiverStartsAndStopsOnWifi() {
        val context = compose.activity.applicationContext
        val runtime = SpotifyRuntime(context)
        val staged = File(context.filesDir, "spotify-test-key")
        val network = context.getSystemService(ConnectivityManager::class.java)!!
        assumeTrue(
            "É necessário um ensaio ARM64 com chave pessoal e Wi-Fi",
            runtime.supported && staged.isFile &&
                network.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        )
        val key = staged.readText().trim()
        staged.delete()
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[RadioViewModel::class.java] }
        val client = OkHttpClient()
        val port = File(runtime.data, "ws.port")
        var ws: WebSocket? = null
        try {
            compose.runOnIdle { model.startSpotify(key, false) }
            try {
                compose.waitUntil(120000) {
                    model.uiState.value.sharing.spotify.configured && model.uiState.value.sharing.spotify.active &&
                        port.isFile && model.uiState.value.sharing.spotify.status.startsWith("Disponível no Spotify")
                }
            } catch (e: ComposeTimeoutException) {
                throw AssertionError(model.uiState.value.sharing.spotify.status + " · " + model.uiState.value.sharing.status, e)
            }
            val auth = CountDownLatch(1)
            ws = client.newWebSocket(
                Request.Builder().url("ws://127.0.0.1:${port.readText().trim()}/").build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        webSocket.send("""{"type":"command","command":"get_auth_state"}""")
                    }
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (JSONObject(text).optString("type") == "auth_state") auth.countDown()
                    }
                }
            )
            assertTrue("O Soloist respondeu à API local", auth.await(10, TimeUnit.SECONDS))
            assertTrue(model.uiState.value.sharing.active)
            compose.runOnIdle { model.stopSpotify() }
            compose.waitUntil(10000) { !model.uiState.value.sharing.spotify.active }
            assertTrue("O catálogo de rádios continua disponível", model.uiState.value.sharing.active)
        } finally {
            ws?.cancel()
            client.dispatcher.executorService.shutdown()
            compose.runOnIdle { model.execute(END) }
            compose.waitUntil(10000) { !model.uiState.value.sharing.active }
        }
    }
}

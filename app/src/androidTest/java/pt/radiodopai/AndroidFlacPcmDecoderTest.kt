package pt.radiodopai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidFlacPcmDecoderTest {
    @Test
    fun decodesBundledFlacWithTheSameSamplesAsFfmpeg() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val source = resources.openRawResource(R.raw.teste).use { it.readBytes() }
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0
        val ip = InetAddress.getByName("127.0.0.1")
        MediaServer(ip, 24, "uuid:vtuner-test", emptyMap(), source, {}).use { server ->
            val port = server.enableInternetRadio(INTERNET_RADIO_PORT, "0123456789ABCDEF", emptySet(), {}, AndroidFlacPcmDecoder, onBrowse = {})
            val request = URL("http://127.0.0.1:$port/ytuner/audio/teste.pcm").openConnection() as HttpURLConnection
            request.connectTimeout = 5000
            request.readTimeout = 20000
            try {
                assertEquals(200, request.responseCode)
                assertEquals("audio/L16;rate=44100;channels=2", request.contentType)
                request.inputStream.use { input ->
                    val buffer = ByteArray(16384)
                    while (true) {
                        val size = input.read(buffer)
                        if (size < 0) break
                        digest.update(buffer, 0, size)
                        count += size
                    }
                }
            } finally {
                request.disconnect()
            }
        }
        assertEquals(9 * 44100 * 2 * 2, count)
        assertEquals("ea845cf718580cb5159d433812878a769b500ffa358c5fd2f68bf546e0ec1bae", digest.digest().joinToString("") { "%02x".format(it) })
    }

    @Test
    fun decodesOggFlacWithTheSameSamplesAsFfmpeg() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0
        assets.open("teste-flac.ogg").use { input ->
            AndroidFlacPcmDecoder.decode(input) { mime, bytes, size ->
                assertEquals("audio/L16;rate=44100;channels=2", mime)
                digest.update(bytes, 0, size)
                count += size
            }
        }
        assertEquals(44100 * 2 * 2, count)
        assertEquals("299b9c11a623e7d237f150da1130d3f8071f12678840f256b41b93a18646e898", digest.digest().joinToString("") { "%02x".format(it) })
    }

    @Test
    fun rejectsHigherBitDepthBeforeEmittingPcm() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val source = resources.openRawResource(R.raw.teste).use { it.readBytes() }
        // STREAMINFO encodes bits per sample minus one in the last bit of byte 20 and first four of byte 21.
        source[20] = (source[20].toInt() or 1).toByte()
        source[21] = ((source[21].toInt() and 15) or 0x70).toByte()
        var emitted = false
        val result = runCatching { AndroidFlacPcmDecoder.decode(source.inputStream()) { _, _, _ -> emitted = true } }
        assertTrue(result.isFailure && !emitted)
    }
}

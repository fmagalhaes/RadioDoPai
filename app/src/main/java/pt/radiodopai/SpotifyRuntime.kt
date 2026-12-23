package pt.radiodopai

import android.content.Context
import android.net.ConnectivityManager
import android.system.Os
import android.util.Base64
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import pt.radiodopai.spotify.DnsBridge

internal class SpotifyRuntime(private val context: Context) {
    val home = File(context.filesDir, "spotify")
    val data = File(home, "data")
    val binary = File(home, "soloist")
    private val native = File(context.applicationInfo.nativeLibraryDir)
    @Volatile private var activeDownload: HttpURLConnection? = null
    val supported get() = File(native, "libsqlaunch.so").isFile && File(native, "libsqdns.so").isFile
    val configured get() = File(data, "credentials/api_key").isFile
    private val libraryNames = mapOf(
        "ld-linux-aarch64.so.1" to "libsqld.so", "libc.so.6" to "libsqc.so", "libm.so.6" to "libsqm.so",
        "libpthread.so.0" to "libsqpthread.so", "libdl.so.2" to "libsqdl.so", "librt.so.1" to "libsqrt.so",
        "libgcc_s.so.1" to "libsqgcc.so", "libatomic.so.1" to "libsqatomic.so", "libpulse.so.0" to "libsqpulse.so"
    )

    fun prepare(status: (String) -> Unit, active: () -> Boolean) {
        require(supported) { "O motor experimental requer a versão ARM64 da app." }
        home.mkdirs()
        data.mkdirs()
        val libraries = File(home, "lib").apply { mkdirs() }
        for ((name, installed) in libraryNames) {
            val link = File(libraries, name)
            java.nio.file.Files.deleteIfExists(link.toPath())
            Os.symlink(File(native, installed).absolutePath, link.absolutePath)
        }
        val network = context.getSystemService(ConnectivityManager::class.java)
        val dns = network.getLinkProperties(network.activeNetwork)?.dnsServers.orEmpty()
        File(home, "r").writeText(dns.joinToString("") { "nameserver ${it.hostAddress?.substringBefore('%')}\n" })
        val roots = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        File(home, "ca.pem").bufferedWriter().use { out ->
            for (name in roots.aliases()) {
                val cert = roots.getCertificate(name) ?: continue
                out.appendLine("-----BEGIN CERTIFICATE-----")
                out.appendLine(Base64.encodeToString(cert.encoded, Base64.NO_WRAP).chunked(64).joinToString("\n"))
                out.appendLine("-----END CERTIFICATE-----")
            }
        }
        val age = versionAge()
        if (age == null || age >= 75) {
            status("A descarregar o motor oficial do Spotify…")
            try {
                download(active)
            } catch (e: Exception) {
                if (age == null || age >= 90 || !active()) throw e
            }
        }
        require(active() && (versionAge() ?: 90) < 90) { "Não consegui iniciar a versão do Spotify Soloist." }
    }

    fun command(vararg args: String, dns: DnsBridge? = null, executable: File = binary): ProcessBuilder {
        val launcher = File(native, "libsqlaunch.so")
        val command = listOf(
            launcher.absolutePath,
            executable.absolutePath,
            File(native, "libsqld.so").absolutePath,
            "--library-path",
            File(home, "lib").absolutePath,
            "@BIN"
        ) + args
        return ProcessBuilder(command).directory(home).redirectErrorStream(true).apply {
            environment()["HOME"] = home.absolutePath
            environment()["TMPDIR"] = context.cacheDir.absolutePath
            environment()["GLIBC_TUNABLES"] = "glibc.pthread.rseq=0"
            environment()["SQ_LD_AUDIT"] = File(native, "libsqaudit.so").absolutePath
            environment()["SQ_LD_PRELOAD"] = File(native, "libsqguard.so").absolutePath +
                if (dns != null) ":${File(native, "libsqdns.so").absolutePath}" else ""
            if (dns != null) environment()["RADIO_DNS_SOCKET"] = dns.name
            environment()["SSL_CERT_FILE"] = File(home, "ca.pem").absolutePath
        }
    }

    private fun versionAge(executable: File = binary): Long? {
        if (!executable.isFile) return null
        return runCatching {
            val process = command("--version", executable = executable).redirectOutput(File(home, "version.txt")).start()
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            if (process.exitValue() != 0) return null
            val version = File(home, "version.txt").readText()
            val build = Regex("build (\\d+)").find(version)?.groupValues?.get(1)?.toLongOrNull() ?: return null
            (System.currentTimeMillis() / 1000 - build).coerceAtLeast(0) / 86400
        }.getOrNull()
    }

    private fun download(active: () -> Boolean) {
        check(active())
        val temporary = File(home, "soloist.download")
        temporary.delete()
        val connection = URL("https://soloist-builds.spotifycdn.com/soloist_release_arm64.tar.gz")
            .openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        connection.instanceFollowRedirects = false
        activeDownload = connection
        try {
            require(connection.responseCode == 200) { "Não consegui descarregar o Spotify Soloist." }
            var found = false
            var total = 0L
            DataInputStream(GZIPInputStream(connection.inputStream)).use { tar ->
                while (active()) {
                    val header = ByteArray(512)
                    tar.readFully(header)
                    if (header.all { it == 0.toByte() }) break
                    val name = String(header, 0, 100, Charsets.US_ASCII).substringBefore('\u0000')
                    val size = String(header, 124, 12, Charsets.US_ASCII).trim('\u0000', ' ').toLong(8)
                    require(size in 0..64_000_000L && total + size <= 80_000_000L)
                    total += size
                    val buffer = ByteArray(32768)
                    val isBinary = name == "soloist" && header[156].toInt() in listOf(0, 48)
                    require(!isBinary || !found)
                    val out = if (isBinary) temporary.outputStream() else null
                    try {
                        var remaining = size
                        while (remaining > 0) {
                            check(active())
                            val n = minOf(remaining, buffer.size.toLong()).toInt()
                            tar.readFully(buffer, 0, n)
                            out?.write(buffer, 0, n)
                            remaining -= n
                        }
                    } finally {
                        out?.close()
                    }
                    if (isBinary) found = true
                    val pad = ((512 - size % 512) % 512).toInt()
                    tar.readFully(ByteArray(pad))
                }
            }
            require(active() && found)
            val elf = ByteArray(20)
            DataInputStream(temporary.inputStream()).use { it.readFully(elf) }
            require(elf.copyOfRange(0, 6).contentEquals(byteArrayOf(127, 69, 76, 70, 2, 1)) && elf[18].toInt() and 255 == 183 && elf[19] == 0.toByte())
            require(temporary.setReadOnly())
            require((versionAge(temporary) ?: 90) < 90)
            android.system.Os.rename(temporary.absolutePath, binary.absolutePath)
        } catch (e: Exception) {
            throw IOException("Não foi possível instalar o motor oficial do Spotify.", e)
        } finally {
            connection.disconnect()
            activeDownload = null
            temporary.delete()
        }
    }

    fun cancelDownload() {
        activeDownload?.disconnect()
    }
}

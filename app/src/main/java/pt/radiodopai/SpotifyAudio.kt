package pt.radiodopai

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

internal val spotifyStation = Station("Spotify", "spotify.flac", "spotify:", "Spotify Connect")
internal const val SPOTIFY_BLOCK = 1024

/** RFC 9639 verbatim subframes, with unknown duration and MD5 for live audio. */
internal class LiveFlac24 {
    private var frame = 0

    fun header(): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).use { out ->
            out.writeBytes("fLaC")
            out.writeByte(0x80)
            out.write(byteArrayOf(0, 0, 34))
            out.writeShort(SPOTIFY_BLOCK)
            out.writeShort(SPOTIFY_BLOCK)
            out.write(ByteArray(6))
            out.writeLong((44100L shl 44) or (1L shl 41) or (23L shl 36))
            out.write(ByteArray(16))
        }
    }.toByteArray()

    fun encode(samples: IntArray): ByteArray {
        require(samples.size == SPOTIFY_BLOCK * 2)
        val bytes = ByteArrayOutputStream(6200)
        bytes.write(byteArrayOf(0xff.toByte(), 0xf8.toByte(), 0xa0.toByte(), 0x1c))
        writeNumber(bytes, frame++)
        bytes.write(crc(bytes.toByteArray(), 8, 0x07))
        for (channel in 0..1) {
            bytes.write(2) // verbatim subframe, no wasted bits
            for (i in channel until samples.size step 2) {
                val value = samples[i]
                require(value in -8388608..8388607)
                bytes.write(value shr 16)
                bytes.write(value shr 8)
                bytes.write(value)
            }
        }
        val checksum = crc(bytes.toByteArray(), 16, 0x8005)
        bytes.write(checksum shr 8)
        bytes.write(checksum)
        return bytes.toByteArray()
    }

    private fun writeNumber(out: ByteArrayOutputStream, number: Int) {
        if (number < 128) {
            out.write(number)
            return
        }
        val count = (2..6).first { number ushr (5 * it + 1) == 0 }
        out.write((0xff shl (8 - count)) or (number ushr (6 * (count - 1))))
        for (shift in count - 2 downTo 0) out.write(0x80 or ((number ushr (shift * 6)) and 0x3f))
    }

    private fun crc(bytes: ByteArray, bits: Int, polynomial: Int): Int {
        var value = 0
        val top = 1 shl (bits - 1)
        val mask = (1 shl bits) - 1
        for (byte in bytes) {
            value = value xor ((byte.toInt() and 0xff) shl (bits - 8))
            repeat(8) { value = if (value and top != 0) (value shl 1) xor polynomial else value shl 1 }
            value = value and mask
        }
        return value
    }
}

/** A bounded live PCM queue. Each HTTP connection begins its own FLAC stream. */
internal class SpotifyLiveSource(private val onReady: () -> Unit) : AutoCloseable {
    private data class Block(val generation: Long, val samples: IntArray)

    private val blocks = LinkedBlockingDeque<Block>(256)
    private val receiving = AtomicBoolean(false)
    val hasReceiver: Boolean get() = receiving.get()
    private var pending = IntArray(SPOTIFY_BLOCK * 2)
    private var used = 0
    @Volatile private var generation = 0L
    @Volatile private var closed = false
    private var ready = false
    @Volatile var track: TrackInfo? = null

    @Synchronized
    fun reset() {
        generation++
        blocks.clear()
        used = 0
        ready = false
    }

    @Synchronized
    fun push(pcm: ByteArray, encoding: Int) {
        if (closed) return
        val width = if (encoding == 1) 2 else 4
        require(encoding in 1..2 && pcm.size % (width * 2) == 0)
        val input = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        while (input.hasRemaining()) {
            pending[used++] = if (encoding == 1) {
                input.short.toInt() shl 8
            } else {
                val sample = input.float
                require(sample.isFinite())
                (sample.toDouble() * 8388608).roundToInt().coerceIn(-8388608, 8388607)
            }
            if (used == pending.size) {
                if (!blocks.offer(Block(generation, pending))) {
                    // A receiver that cannot keep up must start a fresh stream.
                    if (receiving.get()) {
                        generation++
                        blocks.clear()
                        ready = false
                    } else {
                        blocks.pollFirst()
                    }
                    blocks.offer(Block(generation, pending))
                }
                pending = IntArray(SPOTIFY_BLOCK * 2)
                used = 0
                if (!ready) {
                    ready = true
                    if (!hasReceiver) onReady()
                }
            }
        }
    }

    fun transmit(send: (ByteArray) -> Unit): Boolean {
        if (closed || !receiving.compareAndSet(false, true)) return false
        val initialGeneration = generation
        try {
            var block = nextBlock(initialGeneration, 10) ?: return false
            if (closed || initialGeneration != generation) return false
            val flac = LiveFlac24()
            send(flac.header())
            while (!closed && initialGeneration == generation) {
                send(flac.encode(block.samples))
                block = nextBlock(initialGeneration, 5) ?: break
            }
            return true
        } finally {
            receiving.set(false)
            synchronized(this) {
                if (!closed && initialGeneration != generation && ready && blocks.isNotEmpty()) onReady()
            }
        }
    }

    private fun nextBlock(expected: Long, seconds: Long): Block? {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
        while (!closed && generation == expected && System.nanoTime() < deadline) {
            val block = blocks.poll(200, TimeUnit.MILLISECONDS) ?: continue
            if (block.generation == expected) return block
            if (block.generation == generation) blocks.offerFirst(block)
            return null
        }
        return null
    }

    @Synchronized
    override fun close() {
        closed = true
        reset()
    }
}

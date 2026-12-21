package pt.radiodopai

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.ogg.OggExtractor
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decode FLAC without an audio output, mixer, resampling or lossy encoding. */
@OptIn(UnstableApi::class)
internal object AndroidFlacPcmDecoder : FlacPcmDecoder {
    override fun decode(input: InputStream, send: (String, ByteArray, Int) -> Unit) {
        val source = input.buffered()
        source.mark(4)
        val magic = ByteArray(4).also { DataInputStream(source).readFully(it) }
        source.reset()
        val extractor: Extractor = when (String(magic, Charsets.US_ASCII)) {
            "fLaC" -> FlacExtractor()
            "OggS" -> OggExtractor()
            else -> error("A emissão não contém FLAC")
        }
        val extractorInput = DefaultExtractorInput(DataReader(source::read), 0, C.LENGTH_UNSET.toLong())
        val output = DecoderOutput(send)
        try {
            extractor.init(output)
            val seek = PositionHolder()
            while (true) {
                check(!Thread.currentThread().isInterrupted)
                when (extractor.read(extractorInput, seek)) {
                    Extractor.RESULT_END_OF_INPUT -> break
                    Extractor.RESULT_CONTINUE -> Unit
                    else -> error("A emissão FLAC pediu acesso aleatório")
                }
            }
            output.finish()
        } finally {
            extractor.release()
            output.close()
        }
    }

    private class DecoderOutput(private val send: (String, ByteArray, Int) -> Unit) : ExtractorOutput, TrackOutput, AutoCloseable {
        private val frame = ByteArrayOutputStream()
        private var codec: MediaCodec? = null
        private var rate = 0
        private var channels = 0
        private val info = MediaCodec.BufferInfo()
        private var outputVerified = false
        private var eos = false

        override fun track(id: Int, type: Int): TrackOutput {
            require(type == C.TRACK_TYPE_AUDIO)
            return this
        }

        override fun endTracks() = Unit
        override fun seekMap(seekMap: SeekMap) = Unit

        override fun format(format: Format) {
            require(codec == null && format.sampleMimeType == MimeTypes.AUDIO_FLAC)
            // The N-30 has only been verified with 16-bit LPCM in INTERNET RADIO.
            // In particular, never truncate a 24-bit source to 16 bits.
            require(format.pcmEncoding == C.ENCODING_PCM_16BIT)
            rate = format.sampleRate
            channels = format.channelCount
            require(rate in 8000..48000 && channels in 1..2)
            val mediaFormat = MediaFormat.createAudioFormat(MimeTypes.AUDIO_FLAC, rate, channels).apply {
                setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxOf(65536, format.maxInputSize).coerceAtMost(1048576))
                setByteBuffer("csd-0", ByteBuffer.wrap(format.initializationData.single()))
            }
            val next = MediaCodec.createDecoderByType(MimeTypes.AUDIO_FLAC)
            codec = next
            next.configure(mediaFormat, null, null, 0)
            next.start()
        }

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val bytes = ByteArray(minOf(length, 32768))
            val size = input.read(bytes, 0, bytes.size)
            if (size == C.RESULT_END_OF_INPUT) {
                if (!allowEndOfInput) throw EOFException()
            } else {
                append(bytes, 0, size)
            }
            return size
        }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            append(data.data, data.position, length)
            data.skipBytes(length)
        }

        private fun append(bytes: ByteArray, offset: Int, size: Int) {
            require(frame.size() + size <= 1048576)
            frame.write(bytes, offset, size)
        }

        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
            require(size == frame.size() && offset == 0 && cryptoData == null)
            if (size == 0) return
            queue(frame.toByteArray(), timeUs, 0)
            frame.reset()
            drain(0)
        }

        private fun queue(bytes: ByteArray, timeUs: Long, flags: Int) {
            val decoder = requireNotNull(codec)
            val deadline = System.nanoTime() + 10_000_000_000L
            while (true) {
                check(!Thread.currentThread().isInterrupted && System.nanoTime() < deadline)
                val index = decoder.dequeueInputBuffer(10000)
                if (index >= 0) {
                    val buffer = requireNotNull(decoder.getInputBuffer(index))
                    buffer.clear()
                    require(bytes.size <= buffer.remaining())
                    buffer.put(bytes)
                    decoder.queueInputBuffer(index, 0, bytes.size, timeUs, flags)
                    return
                }
                drain(0)
            }
        }

        @Suppress("DEPRECATION")
        private fun drain(waitUs: Long) {
            val decoder = requireNotNull(codec)
            while (!eos) {
                check(!Thread.currentThread().isInterrupted)
                when (val index = decoder.dequeueOutputBuffer(info, waitUs)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> return
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = decoder.outputFormat
                        require(format.getInteger(MediaFormat.KEY_SAMPLE_RATE) == rate && format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == channels)
                        require(!format.containsKey(MediaFormat.KEY_PCM_ENCODING) || format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
                        outputVerified = true
                    }
                    MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                    else -> {
                        check(index >= 0)
                        try {
                            if (info.size > 0) {
                                require(outputVerified && info.size % (2 * channels) == 0)
                                val buffer = requireNotNull(decoder.getOutputBuffer(index)).order(ByteOrder.nativeOrder())
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                // RTP L16 / HTTP audio/L16 is signed PCM in network byte order.
                                val pcm = ByteBuffer.allocate(info.size).order(ByteOrder.BIG_ENDIAN)
                                while (buffer.remaining() >= 2) pcm.putShort(buffer.short)
                                send("audio/L16;rate=$rate;channels=$channels", pcm.array(), info.size)
                            }
                            eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        } finally {
                            decoder.releaseOutputBuffer(index, false)
                        }
                    }
                }
            }
        }

        fun finish() {
            queue(byteArrayOf(), 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            val deadline = System.nanoTime() + 10_000_000_000L
            while (!eos) {
                check(System.nanoTime() < deadline)
                drain(10000)
            }
        }

        override fun close() {
            codec?.let { decoder ->
                runCatching { decoder.stop() }
                decoder.release()
            }
        }
    }
}

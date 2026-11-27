package ao.ceramica.ocorrencias.speech

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import com.k2fsa.sherpa.onnx.WaveReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

const val SAMPLE_RATE = 16_000
private const val CHUNK = SAMPLE_RATE / 10

/**
 * 16 kHz mono capture from the microphone. When `files/debug/feed.wav` exists in the app's external
 * folder (only adb can put it there), that file is played in real time instead, so the whole flow
 * can be measured on a phone with known recordings.
 */
class AudioCapture(private val context: Context) {
    private fun testFeed() = context.getExternalFilesDir("debug")?.let { File(it, "feed.wav") }?.takeIf { it.exists() }

    /**
     * Records until the calling coroutine is cancelled, writing raw PCM16 to [pcm] and passing every
     * 100 ms of samples (-1..1) and its loudness (0..1) to [onChunk].
     */
    @SuppressLint("MissingPermission") // callers ask for RECORD_AUDIO first
    suspend fun capture(pcm: File, onChunk: (FloatArray, Float) -> Unit) = withContext(Dispatchers.IO) {
        DataOutputStream(pcm.outputStream().buffered()).use { out ->
            val feed = testFeed()
            if (feed != null) {
                val samples = WaveReader.readWave(feed.path).samples
                var i = 0
                while (isActive && i < samples.size) {
                    val chunk = samples.copyOfRange(i, minOf(i + CHUNK, samples.size))
                    i += CHUNK
                    write(out, chunk)
                    onChunk(chunk, loudness(chunk))
                    delay(100)
                }
                while (isActive) delay(100) // the file ended; wait for stop like a quiet microphone
                return@use
            }
            val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min, CHUNK * 4),
            )
            val shorts = ShortArray(CHUNK)
            try {
                record.startRecording()
                while (coroutineContext.isActive) {
                    val n = record.read(shorts, 0, CHUNK)
                    if (n <= 0) continue
                    val chunk = FloatArray(n) { shorts[it] / 32768f }
                    write(out, chunk)
                    onChunk(chunk, loudness(chunk))
                }
            } finally {
                record.stop()
                record.release()
            }
        }
    }

    private fun write(out: DataOutputStream, chunk: FloatArray) {
        for (s in chunk) {
            val v = (s * 32767).toInt().coerceIn(-32768, 32767)
            out.writeByte(v and 0xff)
            out.writeByte(v shr 8 and 0xff)
        }
    }

    private fun loudness(chunk: FloatArray): Float {
        var sum = 0.0
        for (s in chunk) sum += s * s
        return (sqrt(sum / chunk.size) * 6).toFloat().coerceIn(0f, 1f)
    }
}

/** Reads raw PCM16 written by [AudioCapture] back as samples. */
fun readPcm(pcm: File): FloatArray {
    val bytes = pcm.readBytes()
    return FloatArray(bytes.size / 2) { i ->
        ((bytes[2 * i].toInt() and 0xff) or (bytes[2 * i + 1].toInt() shl 8)).toShort() / 32768f
    }
}

/** Encodes raw 16 kHz PCM16 to AAC in an .m4a file, about 240 KB a minute. */
fun encodeM4a(pcm: File, target: File) {
    val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1).apply {
        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        setInteger(MediaFormat.KEY_BIT_RATE, 32_000)
        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
    }
    val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    val muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var track = -1
    val info = MediaCodec.BufferInfo()
    RandomAccessFile(pcm, "r").use { input ->
        val total = input.length()
        var read = 0L
        var inputDone = false
        codec.start()
        try {
            while (true) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!
                        val bytes = ByteArray(minOf(buf.remaining().toLong(), total - read).toInt())
                        input.readFully(bytes)
                        buf.put(bytes)
                        val presentationUs = read / 2 * 1_000_000L / SAMPLE_RATE
                        read += bytes.size
                        inputDone = read >= total
                        codec.queueInputBuffer(i, 0, bytes.size, presentationUs, if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                    }
                    o >= 0 -> {
                        val buf = codec.getOutputBuffer(o)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0 && track >= 0) {
                            muxer.writeSampleData(track, buf, info)
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            }
        } finally {
            codec.stop()
            codec.release()
            if (track >= 0) muxer.stop()
            muxer.release()
        }
    }
}

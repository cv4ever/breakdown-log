package ao.ceramica.ocorrencias.speech

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import ao.ceramica.ocorrencias.L10n
import ao.ceramica.ocorrencias.R
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import ao.ceramica.ocorrencias.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** A model file, pinned by revision, size and SHA-256. */
data class ModelFile(val path: String, val url: String, val bytes: Long, val sha256: String)

private const val PARAKEET = "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/ed5d745623472f97cfc2e6c2916ee248798fc5a8"
private const val GEMMA = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/2e12bfd869b2962984f97a1f2a26807316d534cc"

val MODEL_FILES = listOf(
    ModelFile("silero_vad.onnx", "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx", 643_854, "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6"),
    ModelFile("parakeet/tokens.txt", "$PARAKEET/tokens.txt", 93_939, "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"),
    ModelFile("parakeet/decoder.int8.onnx", "$PARAKEET/decoder.int8.onnx", 11_845_274, "0222a86147299d4dee90edf95b6d13827edb42ad8b7c9cf0b2582f030937c0b5"),
    ModelFile("parakeet/joiner.int8.onnx", "$PARAKEET/joiner.int8.onnx", 6_355_277, "cbd02f3696e9944970111fb439d9c3fd365a80374565f13f2b9c7007d253fc98"),
    ModelFile("parakeet/encoder.int8.onnx", "$PARAKEET/encoder.int8.onnx", 652_282_294, "1afbe69c1ffdabee94755f42e4daf1d93549131a3da11356bda84fcef0f2c479"),
    ModelFile("gemma-4-E2B-it.litertlm", "$GEMMA/gemma-4-E2B-it.litertlm", 2_588_147_712, "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c"),
)
val MODELS_BYTES = MODEL_FILES.sumOf { it.bytes }

sealed interface ModelState {
    data object Missing : ModelState
    data class Downloading(val done: Long, val total: Long, val waitingForWifi: Boolean) : ModelState
    data class Failed(val message: String) : ModelState
    data object Ready : ModelState
}

/** Where the speech models live on the phone and whether they are complete. */
class ModelStore(private val context: Context) {
    val dir = File(context.filesDir, "models")
    private val verified = MutableStateFlow(allVerified())
    private val work = WorkManager.getInstance(context)

    fun file(path: String) = File(dir, path)
    private fun marker(f: ModelFile) = File(dir, "${f.path}.verified")
    fun isVerified(f: ModelFile) = marker(f).exists() && file(f.path).length() == f.bytes
    private fun allVerified() = MODEL_FILES.all(::isVerified)

    val ready: StateFlow<Boolean> = verified

    /**
     * Whether this phone can run voice. Filling a form holds 1.6 to 2.6 GB (docs/spike.md, Memory), so phones sold
     * with less than 6 GB of RAM (they report about 5.5 GB) are not offered it; typing works on every phone.
     */
    val supported: Boolean = context.getSystemService(android.app.ActivityManager::class.java)
        .let { am -> android.app.ActivityManager.MemoryInfo().also(am::getMemoryInfo).totalMem } >= MIN_RAM_BYTES

    val state: Flow<ModelState> = combine(verified, work.getWorkInfosForUniqueWorkFlow(WORK)) { ok, infos ->
        val info = infos.firstOrNull()
        when {
            ok -> ModelState.Ready
            info == null -> ModelState.Missing
            info.state == WorkInfo.State.RUNNING -> ModelState.Downloading(
                info.progress.getLong("done", downloadedBytes()), MODELS_BYTES, waitingForWifi = false,
            )
            info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED ->
                ModelState.Downloading(downloadedBytes(), MODELS_BYTES, waitingForWifi = true)
            info.state == WorkInfo.State.FAILED -> ModelState.Failed(info.outputData.getString("error") ?: L10n.s(R.string.voice_failed))
            else -> ModelState.Missing
        }
    }

    fun downloadedBytes() = MODEL_FILES.sumOf { f ->
        if (isVerified(f)) f.bytes else File(dir, "${f.path}.part").takeIf { it.exists() }?.length() ?: 0L
    }

    fun startDownload(allowMobileData: Boolean) {
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (allowMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED).build())
            .build()
        work.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelDownload() = work.cancelUniqueWork(WORK)

    fun delete() {
        cancelDownload()
        dir.deleteRecursively()
        verified.value = false
    }

    internal fun markVerified(f: ModelFile) {
        marker(f).createNewFile()
        verified.value = allVerified()
    }

    /** Bytes the phone must still have free to finish the download. */
    fun bytesStillNeeded() = MODELS_BYTES - downloadedBytes()

    fun freeBytes(): Long = StatFs(context.filesDir.path).availableBytes

    /** The download needs what is left of it plus 500 MB to spare; the worker checks the same. */
    fun enoughSpace() = spaceShort() <= 0

    /** Bytes to free before the download fits; 0 or less when it fits. */
    fun spaceShort() = bytesStillNeeded() + SPARE_BYTES - freeBytes()

    companion object {
        const val WORK = "speech-models"
        const val SPARE_BYTES = 500_000_000L
        const val MIN_RAM_BYTES = 5_500_000_000L
    }
}

/** Downloads the missing model files, resuming partial ones, and checks each against its SHA-256. */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val store = (context.applicationContext as App).graph.models
    private val http = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            if (!store.enoughSpace()) {
                return@withContext Result.failure(workDataOf("error" to L10n.s(R.string.voice_no_space, gb(store.spaceShort()))))
            }
            setForeground(foreground(store.downloadedBytes()))
            for (f in MODEL_FILES) if (!store.isVerified(f)) fetch(f)
            Result.success()
        } catch (e: IOException) {
            if (runAttemptCount < 5) Result.retry() else Result.failure(workDataOf("error" to L10n.s(R.string.voice_failed_detail, e.message.orEmpty())))
        }
    }

    private suspend fun fetch(f: ModelFile) {
        val target = store.file(f.path).apply { parentFile!!.mkdirs() }
        val part = File(target.path + ".part")
        val have = part.length()
        if (have < f.bytes) {
            val request = Request.Builder().url(f.url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
            http.newCall(request).execute().use { res ->
                if (!res.isSuccessful) throw IOException("HTTP ${res.code} for ${f.path}")
                // A server that ignores Range starts from zero; so must we.
                val append = have > 0 && res.code == 206
                RandomAccessFile(part, "rw").use { out ->
                    if (!append) out.setLength(0)
                    out.seek(out.length())
                    val buf = ByteArray(1 shl 16)
                    var lastReport = 0L
                    res.body.byteStream().use { input ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            val now = System.currentTimeMillis()
                            if (now - lastReport > 1000) {
                                lastReport = now
                                val done = store.downloadedBytes()
                                setProgress(workDataOf("done" to done))
                                setForeground(foreground(done))
                            }
                        }
                    }
                }
            }
        }
        if (part.length() != f.bytes || sha256(part) != f.sha256) {
            part.delete()
            throw IOException("${f.path} arrived incomplete")
        }
        if (!part.renameTo(target)) throw IOException("could not store ${f.path}")
        store.markVerified(f)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(1 shl 20).use { input ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun foreground(done: Long): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, L10n.s(R.string.voice_channel), NotificationManager.IMPORTANCE_LOW))
        val pct = (done * 100 / MODELS_BYTES).toInt()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(L10n.s(R.string.voice_downloading))
            .setContentText(L10n.s(R.string.voice_progress, gb(done), gb(MODELS_BYTES)))
            .setProgress(100, pct, false)
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION, notification)
    }

    private companion object {
        const val CHANNEL = "models"
        const val NOTIFICATION = 7
    }
}

fun gb(bytes: Long) = "%.1f GB".format(L10n.locale, bytes / 1e9)

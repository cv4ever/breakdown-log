package ao.ceramica.ocorrencias.sync

import android.content.Context
import ao.ceramica.ocorrencias.BuildConfig
import ao.ceramica.ocorrencias.ui.PLAY_STORE
import ao.ceramica.ocorrencias.ui.installer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Who this phone is, from its invite. Stored in app-private preferences. */
data class Session(val token: String, val name: String, val admin: Boolean)

class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val session: StateFlow<Session?> = state.asStateFlow()

    /** Set when the server stops accepting this phone's token. */
    private val revokedState = MutableStateFlow(prefs.getBoolean("revoked", false))
    val revoked: StateFlow<Boolean> = revokedState.asStateFlow()

    private fun read(): Session? {
        val token = prefs.getString("token", null) ?: return null
        return Session(token, prefs.getString("name", "")!!, prefs.getBoolean("admin", false))
    }

    fun save(s: Session) {
        prefs.edit().putString("token", s.token).putString("name", s.name).putBoolean("admin", s.admin)
            .putBoolean("revoked", false).apply()
        state.value = s
        revokedState.value = false
    }

    fun markRevoked() {
        prefs.edit().putBoolean("revoked", true).apply()
        revokedState.value = true
    }

    /** The seq of the last pulled edit, and that edit's id: the server checks it to notice a restore from backup. */
    var cursor: Long
        get() = prefs.getLong("cursor", 0)
        set(value) = prefs.edit().putLong("cursor", value).apply()

    var cursorId: String?
        get() = prefs.getString("cursorId", null)
        set(value) = prefs.edit().putString("cursorId", value).apply()

    var lastSync: Long
        get() = prefs.getLong("lastSync", 0)
        set(value) = prefs.edit().putLong("lastSync", value).apply()

    /** The server refuses this version (HTTP 426): the list shows "Atualize a app". */
    private val updateRequiredState = MutableStateFlow(false)
    val updateRequired: StateFlow<Boolean> = updateRequiredState.asStateFlow()

    fun setUpdateRequired(required: Boolean) {
        updateRequiredState.value = required
    }
}

class ApiException(val code: Int, message: String) : IOException(message)

@Serializable
data class ApiEdit(
    val id: String,
    val entryId: String,
    val batchId: String,
    val field: String,
    val value: JsonElement,
    val editedAt: String,
    val author: String? = null,
    val seq: Long? = null,
)

@Serializable data class Claimed(val token: String, val name: String, val admin: Boolean)
@Serializable data class PushBody(val edits: List<ApiEdit>)
@Serializable data class Pushed(val seqs: Map<String, Long>)
/** [reset]: the server was restored from a backup and no longer has the edit the phone pulled last. */
@Serializable data class Pulled(val edits: List<ApiEdit>, val last: Long, val reset: Boolean = false)
@Serializable data class InviteCode(val code: String)
@Serializable data class DeviceInfo(
    val id: String,
    val name: String,
    val admin: Boolean,
    val deviceName: String,
    val createdAt: String,
    val lastSeenAt: String? = null,
    val revokedAt: String? = null,
    val app: String? = null,
    val self: Boolean = false,
)
@Serializable data class Devices(val devices: List<DeviceInfo>)
@Serializable private data class ClaimBody(val code: String, val deviceName: String)
@Serializable private data class InviteBody(val name: String, val admin: Boolean)

/** Version and install source, e.g. "0.4.1 (6) play", so the people list shows who still needs an update. */
fun appInfo(context: Context): String {
    val source = when (val i = installer(context)) {
        null -> "sideload"
        PLAY_STORE -> "play"
        else -> i
    }
    return "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) $source"
}

/** The logbook API (docs/sync.md). Every call runs on the IO dispatcher and throws IOException on failure. */
class Api(private val sessions: SessionStore, private val appInfo: String, private val baseUrl: String = BuildConfig.API_URL) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val jsonType = "application/json".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private suspend fun <T> call(build: Request.Builder.() -> Unit, auth: Boolean = true, read: (Response) -> T): T =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().apply(build)
            if (auth) {
                val token = sessions.session.value?.token ?: throw ApiException(401, "not signed in")
                builder.header("Authorization", "Bearer $token").header("X-App", appInfo)
            }
            http.newCall(builder.build()).execute().use { res ->
                if (res.code == 401 && auth) sessions.markRevoked()
                if (auth) sessions.setUpdateRequired(res.code == 426)
                if (!res.isSuccessful) throw ApiException(res.code, res.body.string().take(200))
                read(res)
            }
        }

    private inline fun <reified T> body(value: T): RequestBody = json.encodeToString(value).toRequestBody(jsonType)

    suspend fun claim(code: String, deviceName: String): Claimed =
        call({ url("$baseUrl/v1/devices").post(body(ClaimBody(code, deviceName))) }, auth = false) {
            json.decodeFromString(it.body.string())
        }

    suspend fun push(edits: List<ApiEdit>): Pushed =
        call({ url("$baseUrl/v1/edits").post(body(PushBody(edits))) }) { json.decodeFromString(it.body.string()) }

    suspend fun pull(after: Long, limit: Int, check: String?): Pulled =
        call({ url("$baseUrl/v1/edits?after=$after&limit=$limit" + (check?.let { "&check=$it" } ?: "")) }) { json.decodeFromString(it.body.string()) }

    /** Photos are `/v1/photos/<id>` (JPEG), recordings `/v1/audio/<id>` (M4A). */
    enum class FileKind(val path: String, val mime: String) { PHOTO("photos", "image/jpeg"), AUDIO("audio", "audio/mp4") }

    suspend fun upload(kind: FileKind, id: String, file: File) =
        call({ url("$baseUrl/v1/${kind.path}/$id").put(file.readBytes().toRequestBody(kind.mime.toMediaType())) }) { }

    suspend fun download(kind: FileKind, id: String, target: File) =
        call({ url("$baseUrl/v1/${kind.path}/$id") }) { res ->
            val tmp = File(target.parentFile, "${target.name}.part")
            res.body.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (!tmp.renameTo(target)) throw IOException("could not store ${kind.path}/$id")
        }

    suspend fun invite(name: String, admin: Boolean): String =
        call({ url("$baseUrl/v1/invites").post(body(InviteBody(name, admin))) }) {
            json.decodeFromString<InviteCode>(it.body.string()).code
        }

    suspend fun devices(): List<DeviceInfo> =
        call({ url("$baseUrl/v1/devices") }) { json.decodeFromString<Devices>(it.body.string()).devices }

    suspend fun revoke(id: String) = call({ url("$baseUrl/v1/devices/$id").delete() }) { }
}

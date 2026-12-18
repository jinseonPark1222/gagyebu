package com.gagyebu.app.sync

import android.content.Context
import androidx.core.content.edit
import com.gagyebu.app.data.Repository
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume

/**
 * 구글 드라이브 백업.
 * 사용자의 구글 드라이브 안 '앱 전용 숨은 공간(appDataFolder)'에 백업 파일 하나를 둔다.
 * 다른 앱이나 사람은 볼 수 없고, 우리 서버를 거치지 않는다. 폰을 바꾸면 같은 계정으로 연결해서 불러온다.
 *
 * 연결 상태는 백업 파일에 넣지 않으려고 따로 저장한다 (drive_sync).
 */
class DriveSync(private val context: Context, private val repo: Repository, private val scope: CoroutineScope) {

    data class State(
        val connected: Boolean = false,
        val email: String? = null,
        /** 마지막으로 백업한 때 (밀리초). 0이면 아직 없음 */
        val lastBackupAt: Long = 0,
        /** 자동 백업 켜짐: 처음 연결할 때 드라이브 백업을 불러올지 정한 뒤에 켠다 */
        val auto: Boolean = false,
        /** 구글 쪽 허락이 끊겨서 다시 연결해야 함 */
        val needsReconnect: Boolean = false,
        val busy: Boolean = false,
        val lastError: String? = null,
    )

    /** 드라이브에 있는 백업 요약 */
    data class Remote(val id: String, val savedAt: String, val items: Int, val json: String)

    private val sp = context.getSharedPreferences("drive_sync", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        State(
            connected = sp.getBoolean("connected", false),
            email = sp.getString("email", null),
            lastBackupAt = sp.getLong("last_backup_at", 0L),
            auto = sp.getBoolean("auto", false),
            needsReconnect = sp.getBoolean("needs_reconnect", false),
        )
    )
    val state: StateFlow<State> = _state
    private val lock = Mutex()
    private var pendingJob: Job? = null

    private fun save(s: State) {
        sp.edit {
            putBoolean("connected", s.connected)
            putString("email", s.email)
            putLong("last_backup_at", s.lastBackupAt)
            putBoolean("auto", s.auto)
            putBoolean("needs_reconnect", s.needsReconnect)
        }
        _state.value = s
    }

    private fun update(f: (State) -> State) = save(f(_state.value))

    // ---------- 연결 ----------

    /** 화면에서 '연결하기'로 허락을 받은 뒤 부른다. 이메일을 알아내고 연결됨으로 표시한다. */
    suspend fun onAuthorized(result: AuthorizationResult) {
        val token = result.accessToken ?: throw IOException("토큰을 받지 못했어요")
        val email = runCatching { fetchEmail(token) }.getOrNull()
        update { it.copy(connected = true, email = email ?: it.email, needsReconnect = false, lastError = null) }
    }

    /** 이 폰에서만 연결을 끊는다 (구글 계정의 '연결된 앱'에서 권한을 지울 수도 있음) */
    fun disconnect() {
        pendingJob?.cancel()
        save(State())
    }

    /** 처음 연결 뒤 사용자가 정하면 자동 백업을 켠다 */
    fun enableAuto() = update { it.copy(auto = true) }

    // ---------- 백업·불러오기 ----------

    /** 드라이브에 있는 백업을 읽는다. 없으면 null */
    suspend fun peekRemote(token: String? = null): Remote? = withContext(Dispatchers.IO) {
        val t = token ?: silentToken() ?: throw NeedsReconnect()
        val file = listFiles(t).firstOrNull() ?: return@withContext null
        val json = download(t, file.first)
        val o = runCatching { JSONObject(json) }.getOrNull()
        Remote(
            id = file.first,
            savedAt = o?.optString("exportedAt").orEmpty().ifBlank { file.second },
            items = o?.optJSONArray("ledger")?.length() ?: 0,
            json = json,
        )
    }

    /** 지금 폰 내용을 드라이브에 올린다. 예전 백업은 지운다. */
    suspend fun backupNow(token: String? = null): Boolean = lock.withLock {
        withContext(Dispatchers.IO) {
            update { it.copy(busy = true, lastError = null) }
            try {
                val t = token ?: silentToken() ?: throw NeedsReconnect()
                val json = repo.exportBackupJson()
                val old = listFiles(t)
                val newId = upload(t, json)
                old.filter { it.first != newId }.forEach { runCatching { delete(t, it.first) } }
                update { it.copy(busy = false, lastBackupAt = System.currentTimeMillis(), needsReconnect = false) }
                true
            } catch (e: NeedsReconnect) {
                update { it.copy(busy = false, needsReconnect = true) }
                false
            } catch (e: Exception) {
                update { it.copy(busy = false, lastError = e.message ?: "백업하지 못했어요") }
                false
            }
        }
    }

    /** 드라이브 백업으로 이 폰 내용을 바꾼다 */
    suspend fun restore(remote: Remote) {
        repo.importBackupJson(remote.json)
        update { it.copy(lastBackupAt = System.currentTimeMillis()) }
    }

    /** 내역이 바뀌면 조금 기다렸다가 자동 백업 (연달아 바뀌면 한 번만) */
    fun schedule(delayMs: Long = 60_000) {
        val s = _state.value
        if (!s.connected || !s.auto || s.needsReconnect) return
        pendingJob?.cancel()
        pendingJob = scope.launch {
            delay(delayMs)
            backupNow()
        }
    }

    /** 앱을 열 때: 하루 넘게 백업을 안 했으면 백업 */
    fun onAppStart() {
        val s = _state.value
        if (s.connected && s.auto && System.currentTimeMillis() - s.lastBackupAt > 12 * 60 * 60 * 1000L) schedule(5_000)
    }

    // ---------- 구글 ----------

    /** 화면 없이 토큰 얻기. 다시 허락받아야 하면 null */
    private suspend fun silentToken(): String? = suspendCancellableCoroutine { cont ->
        Identity.getAuthorizationClient(context).authorize(request())
            .addOnSuccessListener { r -> if (cont.isActive) cont.resume(if (r.hasResolution()) null else r.accessToken) }
            .addOnFailureListener { if (cont.isActive) cont.resume(null) }
    }

    private class NeedsReconnect : Exception("다시 연결이 필요해요")

    private fun open(url: String, token: String, method: String = "GET"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $token")
        }

    private fun HttpURLConnection.readOrThrow(): String {
        val code = responseCode
        if (code == 401 || code == 403) throw NeedsReconnect()
        if (code !in 200..299) {
            val err = errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw IOException("드라이브 오류 $code ${err.take(120)}")
        }
        return inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun fetchEmail(token: String): String? {
        val body = open("https://www.googleapis.com/oauth2/v3/userinfo", token).readOrThrow()
        return JSONObject(body).optString("email").ifBlank { null }
    }

    /** 앱 공간의 백업 파일들 (최신 먼저): id to 수정 시각 */
    private fun listFiles(token: String): List<Pair<String, String>> {
        val q = URLEncoder.encode("name = '$FILE_NAME' and trashed = false", "UTF-8")
        val fields = URLEncoder.encode("files(id,modifiedTime)", "UTF-8")
        val order = URLEncoder.encode("modifiedTime desc", "UTF-8")
        val body = open(
            "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$q&fields=$fields&orderBy=$order&pageSize=10",
            token,
        ).readOrThrow()
        val arr = JSONObject(body).optJSONArray("files") ?: JSONArray()
        return (0 until arr.length()).map { arr.getJSONObject(it).let { f -> f.getString("id") to f.optString("modifiedTime") } }
    }

    private fun download(token: String, id: String): String =
        open("https://www.googleapis.com/drive/v3/files/$id?alt=media", token).readOrThrow()

    private fun upload(token: String, json: String): String {
        val boundary = "gagyebu${System.nanoTime()}"
        val meta = JSONObject().put("name", FILE_NAME).put("parents", JSONArray().put("appDataFolder")).toString()
        val body = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n").append(meta).append("\r\n")
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n").append(json).append("\r\n")
            append("--").append(boundary).append("--")
        }.toByteArray(Charsets.UTF_8)
        val c = open("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id", token, "POST")
        c.doOutput = true
        c.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        c.setFixedLengthStreamingMode(body.size)
        c.outputStream.use { it.write(body) }
        return JSONObject(c.readOrThrow()).getString("id")
    }

    private fun delete(token: String, id: String) {
        val c = open("https://www.googleapis.com/drive/v3/files/$id", token, "DELETE")
        val code = c.responseCode
        if (code !in 200..299 && code != 404) throw IOException("지우기 실패 $code")
    }

    companion object {
        const val FILE_NAME = "gagyebu-backup.json"
        private const val SCOPE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"

        /** 앱 전용 드라이브 공간 + 이메일(누구 계정인지 보여주려고) */
        fun request(): AuthorizationRequest = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SCOPE_APPDATA), Scope("email")))
            .build()
    }
}

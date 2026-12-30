package com.gagyebu.app.security

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * 앱 잠금 (PIN 4자리 + 선택으로 지문).
 * PIN은 소금(salt)을 섞은 해시로만 저장한다. 백업 파일에는 들어가지 않는다 (따로 'app_lock' 저장소).
 */
class AppLock(context: Context) {
    private val sp = context.getSharedPreferences("app_lock", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(sp.getString("hash", null) != null)
    val enabled: StateFlow<Boolean> = _enabled

    /** 잠금 방식: pin(4자리) 또는 pattern(3×3 패턴) */
    private val _type = MutableStateFlow(sp.getString("type", TYPE_PIN) ?: TYPE_PIN)
    val type: StateFlow<String> = _type

    private val _bio = MutableStateFlow(sp.getBoolean("bio", false))
    val bio: StateFlow<Boolean> = _bio

    /** 지금 잠겨 있는지 (화면에 잠금 화면을 덮는다) */
    private val _locked = MutableStateFlow(_enabled.value)
    val locked: StateFlow<Boolean> = _locked

    /** 앱이 뒤로 간 시각 (elapsedRealtime). 0이면 아직 안 나감 */
    private var leftAt = 0L

    fun setPin(pin: String) = setSecret(pin, TYPE_PIN)

    /** 패턴: 이은 점 순서 ("0125") */
    fun setPattern(code: String) = setSecret(code, TYPE_PATTERN)

    private fun setSecret(code: String, type: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        sp.edit { putString("salt", salt); putString("hash", hash(salt, code)); putString("type", type); putInt("fails", 0) }
        _type.value = type
        _enabled.value = true
    }

    fun disable() {
        sp.edit { remove("salt"); remove("hash"); remove("bio"); remove("fails"); remove("wait_until"); remove("type") }
        _type.value = TYPE_PIN
        _enabled.value = false
        _bio.value = false
        _locked.value = false
    }

    fun setBio(on: Boolean) {
        sp.edit { putBoolean("bio", on) }
        _bio.value = on
    }

    /** PIN 확인. 5번 틀리면 30초 기다리게 한다 */
    fun check(pin: String): Boolean {
        if (waitSeconds() > 0) return false
        val ok = hash(sp.getString("salt", "") ?: "", pin) == sp.getString("hash", null)
        if (ok) {
            sp.edit { putInt("fails", 0) }
        } else {
            val fails = sp.getInt("fails", 0) + 1
            sp.edit {
                putInt("fails", if (fails >= MAX_FAILS) 0 else fails)
                if (fails >= MAX_FAILS) putLong("wait_until", System.currentTimeMillis() + WAIT_MS)
            }
        }
        return ok
    }

    /** 틀린 횟수 (0~4) */
    fun fails(): Int = sp.getInt("fails", 0)

    /** 더 기다려야 하는 초 (0이면 바로 입력 가능) */
    fun waitSeconds(): Int {
        val until = sp.getLong("wait_until", 0L)
        val left = until - System.currentTimeMillis()
        return if (left > 0) ((left + 999) / 1000).toInt() else 0
    }

    fun unlock() { _locked.value = false }

    /** 앱이 화면에서 사라질 때 */
    fun onBackground() { leftAt = SystemClock.elapsedRealtime() }

    /** 앱이 다시 보일 때: 30초 넘게 나가 있었으면 잠근다 */
    fun onForeground() {
        if (!_enabled.value) return
        if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > GRACE_MS) _locked.value = true
        leftAt = 0L
    }

    private fun hash(salt: String, pin: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        const val TYPE_PIN = "pin"
        const val TYPE_PATTERN = "pattern"
        const val GRACE_MS = 30_000L
        const val MAX_FAILS = 5
        const val WAIT_MS = 30_000L
    }
}

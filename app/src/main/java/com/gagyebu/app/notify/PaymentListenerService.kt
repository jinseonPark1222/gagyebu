package com.gagyebu.app.notify

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.gagyebu.app.repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 폰에 뜨는 알림을 받아 결제 알림만 골라 대기함에 넣는다.
 * 결제로 읽히지 않는 알림은 저장하지 않고 버린다.
 */
class PaymentListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        // 연결될 때 이미 떠 있는 알림도 한 번 읽는다. (중복은 저장소에서 걸러진다)
        val current = runCatching { activeNotifications }.getOrNull() ?: return
        current.forEach { handle(it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        handle(sbn)
    }

    private fun handle(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras ?: return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val body = big?.takeIf { it.isNotBlank() } ?: text.orEmpty()
        if (body.isBlank()) return

        val full = if (title.isNotBlank() && !body.startsWith(title)) "$title\n$body" else body
        val label = appLabel(sbn.packageName)
        val postedAt = sbn.postTime
        scope.launch {
            runCatching { applicationContext.repo.onNotification(sbn.packageName, label, full, postedAt) }
        }
    }

    private fun appLabel(pkg: String): String {
        KNOWN_LABELS[pkg]?.let { return it }
        return runCatching {
            val pm = packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private val KNOWN_LABELS = mapOf(
            "com.kakao.talk" to "카카오톡",
            "viva.republica.toss" to "토스",
            "com.samsung.android.messaging" to "문자",
            "com.google.android.apps.messaging" to "문자",
        )

        fun isEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun component(context: Context) = ComponentName(context, PaymentListenerService::class.java)
    }
}

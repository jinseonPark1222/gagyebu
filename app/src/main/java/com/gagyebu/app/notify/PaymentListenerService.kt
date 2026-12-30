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
        val pkg = sbn.packageName
        val label = appLabel(pkg)
        val trusted = if (isFinancialApp(pkg, label)) label else null
        val postedAt = sbn.postTime
        scope.launch {
            runCatching {
                val repo = applicationContext.repo
                val added = repo.onNotification(pkg, label, full, postedAt, trusted, strictChat = pkg in MESSENGERS)
                if (added != null && repo.prefs.inboxNotify.value) {
                    InboxNotifier.show(applicationContext, added, repo.pendingCountNow())
                }
            }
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
        /** 대화·메일 앱. 이런 곳의 알림은 은행 이름이 문구에 있을 때만 결제로 읽는다. */
        private val CHAT_APPS = setOf(
            "com.kakao.talk",
            "com.samsung.android.messaging",
            "com.google.android.apps.messaging",
            "com.google.android.gm",
            "com.samsung.android.email.provider",
            "org.telegram.messenger",
            "jp.naver.line.android",
            "com.discord",
            "com.instagram.android",
            "com.facebook.orca",
            "com.facebook.katana",
        )

        /** 친구와 대화하는 메신저. 카드사 알림톡 형식일 때만 결제로 읽는다. */
        private val MESSENGERS = setOf(
            "com.kakao.talk",
            "org.telegram.messenger",
            "jp.naver.line.android",
            "com.discord",
            "com.instagram.android",
            "com.facebook.orca",
        )

        /** 앱 이름에 이런 낱말이 있으면 은행·카드·페이 앱으로 본다. */
        private val FINANCE_WORDS = listOf("은행", "뱅크", "뱅킹", "카드", "페이", "증권", "토스", "머니", "Bank", "Pay", "Card")

        /**
         * 이름에 '은행·카드' 같은 낱말이 없는 금융 앱 (대소문자 그대로 비교).
         * 예) 신한 슈퍼SOL, 신한 SOL뱅크, 하나원큐, 새마을금고, 우체국, 신협, 저축은행
         */
        private val FINANCE_NAMES = listOf("SOL", "원큐", "신한", "농협", "새마을", "신협", "우체국", "저축", "금고")

        /** 이름만으로 알기 어려운 금융 앱 */
        private val FINANCE_PACKAGES = setOf(
            "com.kakaobank.channel",
            "viva.republica.toss",
            "com.kakaopay.app",
            "com.kebhana.hanapush",
        )

        fun isFinancialApp(pkg: String, label: String): Boolean {
            if (pkg in CHAT_APPS || "페이스북" in label) return false
            return pkg in FINANCE_PACKAGES ||
                FINANCE_WORDS.any { label.contains(it, ignoreCase = true) } ||
                FINANCE_NAMES.any { label.contains(it) }
        }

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

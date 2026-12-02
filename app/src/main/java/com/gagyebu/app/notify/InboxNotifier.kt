package com.gagyebu.app.notify

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gagyebu.app.R
import com.gagyebu.app.core.TxType
import com.gagyebu.app.data.PendingPayment
import com.gagyebu.app.ui.MainActivity
import com.gagyebu.app.ui.won

/** 대기함에 새 결제가 들어오면 폰 알림을 띄운다. 누르면 대기함이 열린다. */
object InboxNotifier {
    private const val CHANNEL_ID = "inbox_new"
    private const val NOTIFICATION_ID = 2001
    const val EXTRA_OPEN = "open"
    const val OPEN_INBOX = "inbox"

    @SuppressLint("MissingPermission")
    fun show(context: Context, p: PendingPayment, pendingCount: Int) {
        if (!BudgetAlerter.canNotify(context)) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("새 결제 알림")
                .setDescription("대기함에 결제가 들어오면 알려줘요")
                .build()
        )

        val amount = when (p.txType) {
            TxType.CANCEL.name -> "취소 " + won(p.amount)
            TxType.INCOME.name -> "+" + won(p.amount)
            else -> won(p.amount)
        }
        val name = p.merchant.ifBlank { p.issuer ?: p.sourceLabel }
        val title = "대기함에 새 결제: $amount"
        val text = if (pendingCount > 1) "$name · 대기 중 ${pendingCount}건 · 눌러서 정리하기" else "$name · 눌러서 저장하기"

        val open = PendingIntent.getActivity(
            context,
            1,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN, OPEN_INBOX)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_wallet)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }
}

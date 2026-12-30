package com.gagyebu.app.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gagyebu.app.R
import com.gagyebu.app.core.BudgetMath
import com.gagyebu.app.core.Periods
import com.gagyebu.app.data.Repository
import com.gagyebu.app.ui.MainActivity
import com.gagyebu.app.ui.won
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * 이번 달 지출이 예산의 설정한 %에 닿거나 예산을 넘으면 폰 알림을 띄운다.
 * 한 달에 단계마다 한 번만 띄운다.
 */
class BudgetAlerter(private val context: Context, private val repo: Repository) {

    private val lock = Mutex()

    suspend fun check() {
        lock.withLock {
            val prefs = repo.prefs
            if (!prefs.alertEnabled.value) return@withLock
            runCatching { checkCategories() }
            runCatching { checkCards() }
            val budget = prefs.budget.value
            if (budget <= 0) return@withLock

            val ym = repo.currentPeriod()
            val spent = repo.periodSpent(ym)
            val level = BudgetMath.alertLevel(spent, budget, prefs.alertThreshold.value)
            if (level <= prefs.alertLevelSent(ym)) return@withLock
            // 알림 권한이 없으면 기록하지 않는다. 나중에 권한을 켜면 그때 알린다.
            if (!canNotify(context)) return@withLock

            show(level, spent, budget, Periods.daysLeft(LocalDate.now(), ym, repo.startDay()))
            prefs.setAlertLevelSent(ym, level)
        }
    }

    /** 카테고리 예산: 기준에 닿으면 한 번, 넘으면 한 번 (카테고리마다) */
    private suspend fun checkCategories() {
        val prefs = repo.prefs
        val budgets = prefs.catBudgets.value
        if (budgets.isEmpty()) return
        val ym = repo.currentPeriod()
        val spentByTop = repo.periodSpentByTop(ym)
        for ((catId, budget) in budgets) {
            if (budget <= 0) continue
            val spent = spentByTop[catId] ?: 0L
            val level = BudgetMath.alertLevel(spent, budget, prefs.alertThreshold.value)
            if (level <= prefs.catAlertLevelSent(ym, catId)) continue
            if (!canNotify(context)) return
            val name = repo.categoryName(catId) ?: continue
            val percent = BudgetMath.usedPercent(spent, budget)
            val title = if (level >= 2) "$name 예산을 넘었어요" else "$name 예산의 $percent%를 썼어요"
            val text = "이번 달 $name ${won(spent)} / 예산 ${won(budget)}"
            post(CAT_NOTIFICATION_BASE + (catId % 10_000).toInt(), title, text)
            prefs.setCatAlertLevelSent(ym, catId, level)
        }
    }

    /** 카드 예산: 기준에 닿으면 한 번, 넘으면 한 번 (카드마다) */
    private suspend fun checkCards() {
        val prefs = repo.prefs
        val cards = prefs.cards.value.filter { !it.archived && it.budget > 0 }
        if (cards.isEmpty()) return
        val ym = repo.currentPeriod()
        val spentByCard = repo.periodSpentByCard(ym)
        for (card in cards) {
            val spent = spentByCard[card.id] ?: 0L
            val level = BudgetMath.alertLevel(spent, card.budget, prefs.alertThreshold.value)
            if (level <= prefs.cardAlertLevelSent(ym, card.id)) continue
            if (!canNotify(context)) return
            val percent = BudgetMath.usedPercent(spent, card.budget)
            val title = if (level >= 2) "${card.name} 사용한도를 넘었어요" else "${card.name} 사용한도의 $percent%를 썼어요"
            post(CARD_NOTIFICATION_BASE + (card.id % 10_000).toInt(), title, "이번 달 ${card.name} ${won(spent)} / 한도 ${won(card.budget)}")
            prefs.setCardAlertLevelSent(ym, card.id, level)
        }
    }

    @SuppressLint("MissingPermission")
    private fun show(level: Int, spent: Long, budget: Long, daysLeft: Int) {
        val percent = BudgetMath.usedPercent(spent, budget)
        val remaining = budget - spent
        val (title, text) = if (level >= 2) {
            "이번 달 예산을 넘었어요" to "예산보다 ${won(-remaining)} 더 썼어요. (사용 $percent%)"
        } else {
            "이번 달 예산의 $percent%를 썼어요" to
                "남은 생활비 ${won(remaining)} · ${daysLeft}일 동안 하루 ${won(BudgetMath.dailyAllowance(remaining, daysLeft))}씩 쓰면 돼요"
        }
        post(NOTIFICATION_ID, title, text)
    }

    @SuppressLint("MissingPermission")
    private fun post(id: Int, title: String, text: String) {
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("예산 알림")
                .setDescription("이번 달 지출이 예산에 가까워지거나 넘으면 알려줘요")
                .build()
        )

        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_wallet)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(id, notification)
    }

    companion object {
        private const val CHANNEL_ID = "budget_alerts"
        private const val NOTIFICATION_ID = 1001
        private const val CAT_NOTIFICATION_BASE = 20_000
        private const val CARD_NOTIFICATION_BASE = 40_000

        /** 이 앱이 폰 알림을 띄울 수 있는지 (안드로이드 13부터는 권한이 필요하다). */
        fun canNotify(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) return false
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }
}

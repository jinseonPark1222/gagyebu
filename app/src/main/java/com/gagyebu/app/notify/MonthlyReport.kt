package com.gagyebu.app.notify

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gagyebu.app.R
import com.gagyebu.app.data.Time
import com.gagyebu.app.data.Kind
import com.gagyebu.app.data.LedgerItem
import com.gagyebu.app.data.Repository
import com.gagyebu.app.repo
import com.gagyebu.app.ui.MainActivity
import com.gagyebu.app.ui.manwonShort
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * 달마다 결산 알림: 새 기간이 시작되면 지난 기간을 한 번 정리해서 알려준다.
 * 예) "11월 결산: 예산보다 8.2만 원 아꼈어요" / "식비가 지난달보다 12% 늘었어요 · 무지출 7일 · 저축 30만"
 * 하루 두 번 확인하는 백그라운드 작업 + 앱을 열 때 한 번 확인.
 */
object MonthlyReport {
    const val OPEN_STATS_PREFIX = "stats:"
    private const val CHANNEL_ID = "monthly_report"
    private const val NOTIFICATION_ID = 3001
    private const val WORK = "monthly_report"

    fun schedule(context: Context) {
        val req = PeriodicWorkRequestBuilder<Worker>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            runCatching { check(applicationContext, applicationContext.repo) }
            return Result.success()
        }
    }

    data class Report(val title: String, val text: String)

    /** 보낼 때가 됐으면 결산 알림을 띄운다. 처음 깔았거나 업데이트한 뒤에는 다음 달부터 보낸다 */
    suspend fun check(context: Context, repo: Repository) {
        val prefs = repo.prefs
        val prev = repo.currentPeriod().minusMonths(1)
        val key = prev.toString()
        if (prefs.lastReportYm.isEmpty()) { prefs.lastReportYm = key; return }
        if (prefs.lastReportYm >= key) return
        prefs.lastReportYm = key
        if (!prefs.monthlyReportOn.value || !BudgetAlerter.canNotify(context)) return
        val report = build(repo, prev) ?: return
        post(context, report, prev)
    }

    /** 설정에서 '지난달 결산 받아보기': 바로 한 번 보낸다. 보낼 내용이 없으면 false */
    suspend fun sendNow(context: Context, repo: Repository): Boolean {
        val prev = repo.currentPeriod().minusMonths(1)
        val report = build(repo, prev) ?: return false
        post(context, report, prev)
        return true
    }

    /** 지난 기간 결산 내용. 그 기간에 내역이 없으면 null */
    suspend fun build(repo: Repository, ym: YearMonth): Report? {
        val items = repo.itemsInPeriod(ym)
        if (items.isEmpty()) return null
        val before = repo.itemsInPeriod(ym.minusMonths(1))
        val cats = repo.allCategories()
        val saving = repo.savingIds(cats)
        val byId = cats.associateBy { it.id }
        fun topOf(id: Long?): Long? { var c = id?.let { byId[it] }; while (c?.parentId != null) c = byId[c.parentId]; return c?.id }
        fun spend(list: List<LedgerItem>) = list.filter { it.kind == Kind.EXPENSE && it.categoryId !in saving }
        val spent = spend(items).sumOf { it.amount }
        val saved = items.filter { it.kind == Kind.EXPENSE && it.categoryId in saving }.sumOf { it.amount }
        val budget = repo.prefs.budget.value
        val name = "${ym.monthValue}월"

        val title = when {
            budget <= 0 -> "$name 결산: ${manwonShort(spent)} 썼어요"
            spent <= budget -> "$name 결산: 예산보다 ${manwonShort(budget - spent)} 아꼈어요 👏"
            else -> "$name 결산: 예산보다 ${manwonShort(spent - budget)} 더 썼어요"
        }

        val parts = mutableListOf<String>()
        // 지난달보다 가장 많이 늘어난 카테고리 (지난달에도 썼던 것만, 1만 원 넘게 늘었을 때)
        val now = spend(items).groupBy { topOf(it.categoryId) }.mapValues { (_, v) -> v.sumOf { it.amount } }
        val old = spend(before).groupBy { topOf(it.categoryId) }.mapValues { (_, v) -> v.sumOf { it.amount } }
        now.filterKeys { it != null && (old[it] ?: 0L) > 0 }
            .map { (id, v) -> Triple(id!!, v, v - old[id]!!) }
            .filter { it.third >= 10_000 }
            .maxByOrNull { it.third * 100 / old[it.first]!! }
            ?.let { (id, v, _) ->
                val pct = ((v - old[id]!!) * 100 / old[id]!!).toInt()
                parts += "${byId[id]?.emoji ?: ""}${byId[id]?.name} 지난달보다 +$pct%"
            }
        // 무지출 데이
        val first = Time.toLocal(repo.firstItemAtNow() ?: items.minOf { it.occurredAt }).toLocalDate()
        val start = Time.toLocal(repo.periodStartMillis(ym)).toLocalDate()
        val end = Time.toLocal(repo.periodEndMillis(ym)).toLocalDate()
        val spentDays = spend(items).filter { it.amount > 0 }.map { Time.toLocal(it.occurredAt).toLocalDate() }.toSet()
        var d: LocalDate = if (start.isBefore(first)) first else start
        var noSpend = 0
        while (d.isBefore(end)) { if (d !in spentDays) noSpend++; d = d.plusDays(1) }
        if (noSpend > 0) parts += "무지출 ${noSpend}일"
        if (saved > 0) parts += "저축 ${manwonShort(saved)}"
        if (parts.isEmpty()) parts += "쓴 돈 ${manwonShort(abs(spent))}"
        return Report(title, parts.joinToString(" · ") + "\n눌러서 $name 통계 보기")
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, r: Report, ym: YearMonth) {
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("달마다 결산")
                .setDescription("새 달이 시작되면 지난달 소비를 정리해서 알려줘요")
                .build()
        )
        val open = PendingIntent.getActivity(
            context,
            3,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(InboxNotifier.EXTRA_OPEN, OPEN_STATS_PREFIX + ym.toString()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_wallet)
            .setContentTitle(r.title)
            .setContentText(r.text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION_ID, n)
    }
}

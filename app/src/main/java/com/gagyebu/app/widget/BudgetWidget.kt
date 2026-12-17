package com.gagyebu.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.gagyebu.app.GagyebuApp
import com.gagyebu.app.R
import com.gagyebu.app.core.BudgetMath
import com.gagyebu.app.core.Periods
import com.gagyebu.app.notify.InboxNotifier
import com.gagyebu.app.repo
import com.gagyebu.app.ui.MainActivity
import com.gagyebu.app.ui.won
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * 홈 화면 위젯: 이번 달 남은 생활비(예산이 없으면 쓴 돈), 사용 %, 대기함 건수, + 입력 버튼.
 * 사용자가 홈 화면에 추가했을 때만 보인다 (더보기 → 홈 화면 위젯에서 추가하거나, 홈 화면을 길게 눌러 추가).
 */
class BudgetWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val result = goAsync()
        (context.applicationContext as GagyebuApp).appScope.launch {
            try {
                runCatching { render(context, manager, ids) }
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        const val OPEN_ENTRY = "entry"

        /** 홈 화면에 위젯이 있으면 새 숫자로 바꾼다. 내역·대기함·예산이 바뀔 때 부른다. */
        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, BudgetWidget::class.java))
            if (ids.isEmpty()) return
            render(context, manager, ids)
        }

        /** 이 폰의 홈 화면이 '위젯 바로 추가'를 지원하면 추가 창을 띄운다. 못 하면 false. */
        fun requestPin(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            if (!manager.isRequestPinAppWidgetSupported) return false
            return manager.requestPinAppWidget(ComponentName(context, BudgetWidget::class.java), null, null)
        }

        fun isAdded(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            return manager.getAppWidgetIds(ComponentName(context, BudgetWidget::class.java)).isNotEmpty()
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val repo = context.repo
            val ym = repo.currentPeriod()
            val spent = repo.periodSpent(ym)
            val budget = repo.prefs.budget.value
            val pending = repo.pendingCountNow()
            val daysLeft = Periods.daysLeft(LocalDate.now(), ym, repo.startDay())

            val views = RemoteViews(context.packageName, R.layout.widget_budget)
            val ink = ContextCompat.getColor(context, R.color.widget_ink)
            val orange = ContextCompat.getColor(context, R.color.widget_orange)
            if (budget > 0) {
                val left = budget - spent
                val over = left < 0
                val percent = BudgetMath.usedPercent(spent, budget)
                views.setTextViewText(R.id.w_label, if (over) "예산을 넘었어요" else "남은 생활비")
                views.setTextViewText(R.id.w_amount, if (over) "−" + won(-left) else won(left))
                views.setTextColor(R.id.w_amount, if (over) orange else ink)
                views.setViewVisibility(R.id.w_bar, View.VISIBLE)
                views.setProgressBar(R.id.w_bar, 100, percent.coerceIn(0, 100), false)
                views.setTextViewText(
                    R.id.w_sub,
                    if (over) "쓴 돈 ${won(spent)} · $percent%"
                    else "쓴 돈 ${won(spent)} · $percent%\n하루 ${won(BudgetMath.dailyAllowance(left, daysLeft))}씩 · ${daysLeft}일 남음",
                )
            } else {
                views.setTextViewText(R.id.w_label, "이번 달 쓴 돈")
                views.setTextViewText(R.id.w_amount, won(spent))
                views.setTextColor(R.id.w_amount, ink)
                views.setViewVisibility(R.id.w_bar, View.GONE)
                views.setTextViewText(R.id.w_sub, "예산을 정하면 남은 돈이 보여요")
            }
            if (pending > 0) {
                views.setViewVisibility(R.id.w_inbox, View.VISIBLE)
                views.setTextViewText(R.id.w_inbox, "대기함 ${pending}건")
            } else {
                views.setViewVisibility(R.id.w_inbox, View.GONE)
            }
            views.setOnClickPendingIntent(R.id.w_root, open(context, 0, null))
            views.setOnClickPendingIntent(R.id.w_add, open(context, 1, OPEN_ENTRY))
            views.setOnClickPendingIntent(R.id.w_inbox, open(context, 2, InboxNotifier.OPEN_INBOX))
            manager.updateAppWidget(ids, views)
        }

        private fun open(context: Context, requestCode: Int, target: String?): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (target != null) intent.putExtra(InboxNotifier.EXTRA_OPEN, target)
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}

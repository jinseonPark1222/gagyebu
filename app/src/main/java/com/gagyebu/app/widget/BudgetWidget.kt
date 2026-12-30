package com.gagyebu.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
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
import com.gagyebu.app.data.Kind
import com.gagyebu.app.ui.shortWon
import com.gagyebu.app.ui.won
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 홈 화면 위젯 (0.8.0): 앱 홈의 예산 카드와 같은 모양.
 * 남은 생활비(예산이 없으면 쓴 돈), 하루 권장, 큰 바(안에 '% 사용'·예산, 위에 오늘선), 오늘선 비교, 저축, 대기함 건수, + 입력.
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

    /** 위젯 크기를 바꾸면 바를 새 너비로 다시 그린다 */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: android.os.Bundle) {
        onUpdate(context, manager, intArrayOf(id))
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
            val sd = repo.startDay()
            val spent = repo.periodSpent(ym)
            val budget = repo.prefs.budget.value
            val pending = repo.pendingCountNow()
            val today = LocalDate.now()
            val daysLeft = Periods.daysLeft(today, ym, sd)
            // 저축: 이번 기간 저축 카테고리로 넣은 돈
            val saving = repo.savingIds(repo.allCategories())
            val saved = repo.itemsInPeriod(ym).filter { it.kind == Kind.EXPENSE && it.categoryId in saving }.sumOf { it.amount }
            // 오늘선: 기간 중 오늘까지 지난 날짜 비율
            val first = Periods.start(ym, sd)
            val total = ChronoUnit.DAYS.between(first, Periods.endExclusive(ym, sd)).coerceAtLeast(1)
            val todayPct = ((ChronoUnit.DAYS.between(first, today) + 1) * 100 / total).toInt().coerceIn(0, 100)

            val ink = ContextCompat.getColor(context, R.color.widget_ink)
            val orange = ContextCompat.getColor(context, R.color.widget_orange)
            val tealText = ContextCompat.getColor(context, R.color.widget_teal_text)

            for (id in ids) {
                val views = RemoteViews(context.packageName, R.layout.widget_budget)
                if (budget > 0) {
                    val left = budget - spent
                    val over = left < 0
                    val percent = BudgetMath.usedPercent(spent, budget)
                    views.setTextViewText(R.id.w_label, if (over) "예산을 넘었어요" else "남은 생활비")
                    views.setTextColor(R.id.w_label, if (over) orange else ContextCompat.getColor(context, R.color.widget_muted))
                    views.setTextViewText(R.id.w_amount, if (over) "−" + won(-left) else won(left))
                    views.setTextColor(R.id.w_amount, if (over) orange else ink)
                    views.setViewVisibility(R.id.w_daily_box, View.VISIBLE)
                    views.setTextViewText(R.id.w_daily_label, "하루 권장 · ${daysLeft}일 남음")
                    views.setTextViewText(R.id.w_daily, won(BudgetMath.dailyAllowance(left, daysLeft)))
                    // 바 너비: 위젯 크기(dp)에서 좌우 여백을 뺀 만큼
                    val opts = manager.getAppWidgetOptions(id)
                    val widthDp = (opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0).takeIf { it > 0 } ?: 300) - 30
                    views.setViewVisibility(R.id.w_bar, View.VISIBLE)
                    views.setImageViewBitmap(R.id.w_bar, drawBar(context, widthDp, percent, todayPct, budget, over))
                    val diff = percent - todayPct
                    views.setTextViewText(
                        R.id.w_sub,
                        when {
                            diff > 0 -> "오늘선보다 빨리 쓰는 중 (+$diff%)"
                            diff < 0 -> "오늘선보다 ${-diff}% 덜 썼어요 👍"
                            else -> "오늘선과 딱 맞게 쓰고 있어요"
                        },
                    )
                    views.setTextColor(R.id.w_sub, if (diff > 0) orange else tealText)
                } else {
                    views.setTextViewText(R.id.w_label, "이번 달 쓴 돈")
                    views.setTextViewText(R.id.w_amount, won(spent))
                    views.setTextColor(R.id.w_amount, ink)
                    views.setViewVisibility(R.id.w_daily_box, View.GONE)
                    views.setViewVisibility(R.id.w_bar, View.GONE)
                    views.setTextViewText(R.id.w_sub, "예산을 정하면 남은 돈과 오늘선이 보여요")
                    views.setTextColor(R.id.w_sub, ContextCompat.getColor(context, R.color.widget_muted))
                }
                if (saved > 0) {
                    views.setViewVisibility(R.id.w_saved, View.VISIBLE)
                    views.setTextViewText(R.id.w_saved, "저축 ${shortWon(saved)}")
                } else {
                    views.setViewVisibility(R.id.w_saved, View.GONE)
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
                manager.updateAppWidget(id, views)
            }
        }

        /** 큰 바 그림: 채운 부분 + 오늘선 + 안쪽 'N% 사용'(왼쪽)·'예산 120만'(오른쪽). 앱 홈 카드와 같은 모양 */
        private fun drawBar(context: Context, widthDp: Int, percent: Int, todayPct: Int, budget: Long, over: Boolean): Bitmap {
            val d = context.resources.displayMetrics.density
            val w = (widthDp.coerceIn(120, 600) * d).toInt()
            val h = (28 * d).toInt()
            val r = 10 * d
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val clip = Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, Path.Direction.CW) }
            c.clipPath(clip)
            p.color = ContextCompat.getColor(context, R.color.widget_track)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            p.color = ContextCompat.getColor(context, if (over) R.color.widget_orange else R.color.widget_teal)
            val fill = w * percent.coerceIn(0, 100) / 100f
            c.drawRoundRect(RectF(0f, 0f, fill, h.toFloat()), r, r, p)
            // 오늘선
            p.color = ContextCompat.getColor(context, R.color.widget_ink)
            p.alpha = 140
            val x = w * todayPct / 100f
            c.drawRoundRect(RectF(x - d, 3 * d, x + d, h - 3 * d), d, d, p)
            p.alpha = 255
            // 안쪽 글씨
            p.textSize = 13 * d
            p.typeface = Typeface.DEFAULT_BOLD
            p.color = if (percent >= 22) Color.WHITE else ContextCompat.getColor(context, R.color.widget_ink)
            val baseline = h / 2f - (p.descent() + p.ascent()) / 2
            c.drawText("$percent% 사용", 12 * d, baseline, p)
            p.textSize = 12 * d
            p.typeface = Typeface.DEFAULT
            p.color = ContextCompat.getColor(context, R.color.widget_muted)
            val label = "예산 ${shortWon(budget)}"
            c.drawText(label, w - 12 * d - p.measureText(label), h / 2f - (p.descent() + p.ascent()) / 2, p)
            return bmp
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

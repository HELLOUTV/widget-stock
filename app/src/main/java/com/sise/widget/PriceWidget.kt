package com.sise.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 홈 화면 위젯 */
class PriceWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(ctx, mgr, id)
        PriceWorker.schedule(ctx)
        // 마지막 갱신이 10분보다 오래됐으면 한 번 바로 받아오기
        if (System.currentTimeMillis() - QuoteCache.lastUpdated(ctx) > 10 * 60 * 1000L) {
            PriceWorker.runOnce(ctx)
        }
    }

    override fun onEnabled(ctx: Context) {
        PriceWorker.schedule(ctx)
    }

    override fun onDisabled(ctx: Context) {
        PriceWorker.cancel(ctx)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action != ACTION_REFRESH) return

        // 위젯을 탭하면 바로 갱신
        showUpdating(ctx)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(20_000) { Updater.refresh(ctx) }
            } catch (e: Throwable) {
                updateAll(ctx) // "갱신 중…" 표시를 원래대로
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.sise.widget.ACTION_REFRESH"

        private fun ids(ctx: Context, mgr: AppWidgetManager): IntArray =
            mgr.getAppWidgetIds(ComponentName(ctx, PriceWidget::class.java))

        /** 저장된 시세로 모든 위젯 다시 그리기 */
        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = ids(ctx, mgr)
            if (ids.isEmpty()) return
            for (id in ids) render(ctx, mgr, id)
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.list)
        }

        private fun showUpdating(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            for (id in ids(ctx, mgr)) {
                val views = RemoteViews(ctx.packageName, R.layout.widget_price)
                views.setTextViewText(R.id.updated, ctx.getString(R.string.updating))
                mgr.partiallyUpdateAppWidget(id, views)
            }
        }

        @Suppress("DEPRECATION")
        private fun render(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_price)

            // 리스트 내용은 PriceListService 가 채움
            val svc = Intent(ctx, PriceListService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            views.setRemoteAdapter(R.id.list, svc)
            views.setEmptyView(R.id.list, R.id.empty)

            val last = QuoteCache.lastUpdated(ctx)
            views.setTextViewText(
                R.id.updated,
                if (last > 0) timeLabel(last) else ctx.getString(R.string.tap_to_refresh),
            )

            // 제목 탭 → 종목 설정 화면, 나머지 탭 → 즉시 갱신
            views.setOnClickPendingIntent(R.id.title, openApp(ctx))
            views.setOnClickPendingIntent(R.id.updated, refresh(ctx, mutable = false))
            views.setOnClickPendingIntent(R.id.refresh, refresh(ctx, mutable = false))
            views.setOnClickPendingIntent(R.id.empty, refresh(ctx, mutable = false))
            views.setPendingIntentTemplate(R.id.list, refresh(ctx, mutable = true))

            mgr.updateAppWidget(id, views)
        }

        private fun timeLabel(time: Long): String {
            val then = Calendar.getInstance().apply { timeInMillis = time }
            val now = Calendar.getInstance()
            val sameDay = then.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
            val pattern = if (sameDay) "HH:mm" else "M/d HH:mm"
            return SimpleDateFormat(pattern, Locale.KOREA).format(Date(time)) + " 기준"
        }

        private fun refresh(ctx: Context, mutable: Boolean): PendingIntent {
            val intent = Intent(ctx, PriceWidget::class.java).setAction(ACTION_REFRESH)
            val mutability =
                if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or mutability
            return PendingIntent.getBroadcast(ctx, if (mutable) 1 else 0, intent, flags)
        }

        private fun openApp(ctx: Context): PendingIntent {
            val intent = Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return PendingIntent.getActivity(
                ctx, 2, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}

package com.sise.widget

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.util.Locale
import kotlin.math.abs

/** 위젯 리스트의 각 줄(종목명 · 가격 · 등락률)을 만들어 주는 서비스 */
class PriceListService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext)

    private class Factory(private val ctx: Context) : RemoteViewsFactory {
        private var items: List<Quote> = emptyList()

        override fun onCreate() {}

        override fun onDataSetChanged() {
            items = QuoteCache.load(ctx)
        }

        override fun onDestroy() {}

        override fun getCount(): Int = items.size

        override fun getViewAt(position: Int): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_item)
            val q = items.getOrNull(position) ?: return rv

            rv.setTextViewText(R.id.name, q.name)
            rv.setTextViewText(R.id.price, q.price)
            rv.setTextColor(R.id.price, if (q.stale) DIM else WHITE)

            val pct = q.changePct
            rv.setTextViewText(
                R.id.change,
                if (pct == null) "—" else String.format(Locale.US, "%+.2f%%", pct),
            )
            // 한국식: 상승 빨강, 하락 파랑
            rv.setTextColor(
                R.id.change,
                when {
                    pct == null || abs(pct) < 0.005 -> GRAY
                    pct > 0 -> RED
                    else -> BLUE
                },
            )

            // 줄을 탭해도 즉시 갱신 (템플릿 인텐트에 합쳐짐)
            rv.setOnClickFillInIntent(R.id.item_root, Intent())
            return rv
        }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long = position.toLong()
        override fun hasStableIds(): Boolean = true
    }

    companion object {
        private val WHITE = 0xFFFFFFFF.toInt()
        private val DIM = 0x80FFFFFF.toInt()
        private val GRAY = 0xFFAAAAAA.toInt()
        private val RED = 0xFFFF5A5F.toInt()
        private val BLUE = 0xFF4DA3FF.toInt()
    }
}

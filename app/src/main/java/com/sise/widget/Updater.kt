package com.sise.widget

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** 시세 조회 → 저장 → 위젯 다시 그리기. 동시에 두 번 돌지 않게 잠금 */
object Updater {
    private val mutex = Mutex()

    suspend fun refresh(ctx: Context): List<Quote> = mutex.withLock {
        val app = ctx.applicationContext
        val quotes = PriceRepository.fetchAll(app)
        val anyOk = quotes.isEmpty() || quotes.any { !it.stale }
        // 하나도 못 받았으면(인터넷 끊김 등) 갱신 시각은 그대로 둠
        val time = if (anyOk) System.currentTimeMillis() else QuoteCache.lastUpdated(app)
        QuoteCache.save(app, quotes, time)
        PriceWidget.updateAll(app)
        if (!anyOk) throw IOException("시세를 하나도 받지 못했어요. 인터넷 연결을 확인해 주세요.")
        quotes
    }
}

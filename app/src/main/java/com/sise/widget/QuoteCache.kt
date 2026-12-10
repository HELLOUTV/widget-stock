package com.sise.widget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 위젯 한 줄에 표시할 시세.
 * @param changePct 전일 대비 등락률(%). 모르면 null
 * @param stale 이번 갱신에 실패해서 이전 값을 그대로 보여주는 중이면 true
 */
data class Quote(
    val key: String,
    val name: String,
    val price: String,
    val changePct: Double?,
    val stale: Boolean = false,
)

/** 마지막으로 받아온 시세를 저장해 두는 곳 (위젯 리스트가 여기서 읽음) */
object QuoteCache {
    private const val FILE = "cache"
    private const val KEY_QUOTES = "quotes"
    private const val KEY_TIME = "time"

    fun save(ctx: Context, quotes: List<Quote>, time: Long) {
        val arr = JSONArray()
        for (q in quotes) {
            val o = JSONObject()
                .put("k", q.key)
                .put("n", q.name)
                .put("p", q.price)
                .put("s", q.stale)
            val pct = q.changePct
            if (pct != null && pct.isFinite()) o.put("c", pct)
            arr.put(o)
        }
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY_QUOTES, arr.toString())
            .putLong(KEY_TIME, time)
            .apply()
    }

    fun load(ctx: Context): List<Quote> = try {
        val raw = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(KEY_QUOTES, null) ?: "[]"
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Quote(
                key = o.getString("k"),
                name = o.getString("n"),
                price = o.getString("p"),
                changePct = if (o.has("c")) o.getDouble("c") else null,
                stale = o.optBoolean("s", false),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun lastUpdated(ctx: Context): Long =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getLong(KEY_TIME, 0L)
}

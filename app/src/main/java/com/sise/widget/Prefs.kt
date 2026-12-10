package com.sise.widget

import android.content.Context

/** 위젯에 띄울 종목 하나. label 이 있으면 이름 대신 표시. */
data class Entry(val code: String, val label: String?)

/** 사용자가 입력한 종목 목록 저장소 */
object Prefs {
    private const val FILE = "settings"

    const val KEY_COINS = "coins"
    const val KEY_US = "us"
    const val KEY_KR = "kr"
    const val KEY_FX = "fx"

    private val DEFAULTS = mapOf(
        KEY_COINS to "BTC, ETH, XRP, SOL",
        KEY_US to "AAPL, NVDA, TSLA",
        KEY_KR to "005930, 000660",
        KEY_FX to "KRW=X, ^IXIC, ^GSPC, ^KS11",
    )

    fun get(ctx: Context, key: String): String =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(key, null) ?: DEFAULTS[key].orEmpty()

    fun set(ctx: Context, key: String, value: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(key, value.trim()).apply()
    }

    /** "005930:삼성전자, 000660" → [Entry(005930, 삼성전자), Entry(000660, null)] */
    fun entries(ctx: Context, key: String): List<Entry> =
        get(ctx, key)
            .split(',', '\n', ';', '，')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { raw ->
                val i = raw.indexOf(':')
                if (i > 0) {
                    Entry(raw.substring(0, i).trim(), raw.substring(i + 1).trim().ifEmpty { null })
                } else {
                    Entry(raw, null)
                }
            }
            .distinctBy { it.code.uppercase() }
}

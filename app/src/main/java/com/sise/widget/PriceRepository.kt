package com.sise.widget

import android.content.Context
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/**
 * 시세 받아오기
 *  - 코인: 업비트 공개 API (키 필요 없음)
 *  - 미국 주식 · 환율 · 지수: 야후 파이낸스 차트 API (비공식, 키 필요 없음)
 *  - 한국 주식: 네이버 증권 모바일 API (비공식) → 실패하면 야후로 재시도
 */
object PriceRepository {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; SM-S928N) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private const val UPBIT = "https://api.upbit.com/v1/ticker?markets="
    private const val YAHOO = "https://query1.finance.yahoo.com/v8/finance/chart/"
    private const val NAVER = "https://m.stock.naver.com/api/stock/"

    /** 환율·지수 코드 → 위젯에 보일 한글 이름 */
    private val FX_NAMES = mapOf(
        "KRW=X" to "원/달러",
        "JPYKRW=X" to "원/100엔",
        "EURKRW=X" to "원/유로",
        "CNYKRW=X" to "원/위안",
        "^IXIC" to "나스닥",
        "^GSPC" to "S&P 500",
        "^DJI" to "다우",
        "^SOX" to "필라델피아 반도체",
        "^VIX" to "VIX",
        "^KS11" to "코스피",
        "^KQ11" to "코스닥",
        "^N225" to "니케이",
        "^TNX" to "미국 10년물",
        "DX-Y.NYB" to "달러인덱스",
        "GC=F" to "금",
        "CL=F" to "WTI 원유",
    )

    private class Task(val key: String, val fallbackName: String, val job: Deferred<Quote?>)
    private class Yahoo(val price: Double, val pct: Double?)

    /** 설정된 모든 종목을 병렬로 조회. 실패한 종목은 이전 값을 stale 로 표시해서 돌려줌 */
    suspend fun fetchAll(ctx: Context): List<Quote> = coroutineScope {
        val previous = QuoteCache.load(ctx).associateBy { it.key }
        val tasks = ArrayList<Task>()

        // 1) 코인 — 업비트에 한 번에 요청
        val coins = Prefs.entries(ctx, Prefs.KEY_COINS).map { it to upbitMarket(it.code) }
        val upbit = async(Dispatchers.IO) {
            runCatching { fetchUpbit(coins.map { it.second }) }.getOrDefault(emptyMap())
        }
        for ((entry, market) in coins) {
            val key = "C:$market"
            val name = entry.label ?: market.substringAfter('-')
            tasks += Task(key, name, async {
                upbit.await()[market]?.let { (price, pct) ->
                    Quote(key, name, formatCoin(market, price), pct)
                }
            })
        }

        // 2) 미국 주식
        for (entry in Prefs.entries(ctx, Prefs.KEY_US)) {
            val sym = entry.code.uppercase(Locale.ROOT)
            val key = "US:$sym"
            val name = entry.label ?: sym
            tasks += Task(key, name, async(Dispatchers.IO) {
                runCatching { fetchYahoo(sym) }.getOrNull()?.let { y ->
                    Quote(key, name, "\$" + fmt(y.price, "#,##0.00"), y.pct)
                }
            })
        }

        // 3) 한국 주식
        for (entry in Prefs.entries(ctx, Prefs.KEY_KR)) {
            val code = entry.code.uppercase(Locale.ROOT)
            val key = "KR:$code"
            tasks += Task(key, entry.label ?: code, async(Dispatchers.IO) {
                runCatching { fetchKr(key, code, entry.label) }.getOrNull()
            })
        }

        // 4) 환율·지수
        for (entry in Prefs.entries(ctx, Prefs.KEY_FX)) {
            val sym = entry.code.uppercase(Locale.ROOT)
            val key = "FX:$sym"
            val name = entry.label ?: FX_NAMES[sym] ?: sym
            tasks += Task(key, name, async(Dispatchers.IO) {
                runCatching { fetchYahoo(sym) }.getOrNull()?.let { y ->
                    val price = if (sym == "JPYKRW=X") y.price * 100.0 else y.price
                    Quote(key, name, fmt(price, "#,##0.00"), y.pct)
                }
            })
        }

        tasks.map { t ->
            t.job.await()
                ?: previous[t.key]?.copy(stale = true)
                ?: Quote(t.key, t.fallbackName, "—", null, stale = true)
        }
    }

    // ---------------- 업비트 ----------------

    private fun upbitMarket(code: String): String {
        val c = code.uppercase(Locale.ROOT)
        return if (c.contains('-')) c else "KRW-$c"
    }

    private fun fetchUpbit(markets: List<String>): Map<String, Pair<Double, Double>> {
        if (markets.isEmpty()) return emptyMap()
        return try {
            parseUpbit(httpGet(UPBIT + markets.joinToString(",")))
        } catch (e: Exception) {
            // 잘못된 심볼이 하나라도 섞이면 묶음 요청 전체가 실패하므로 하나씩 다시 조회
            val out = HashMap<String, Pair<Double, Double>>()
            for (m in markets) {
                runCatching { out.putAll(parseUpbit(httpGet(UPBIT + m))) }
            }
            out
        }
    }

    private fun parseUpbit(body: String): Map<String, Pair<Double, Double>> {
        val arr = JSONArray(body)
        val out = HashMap<String, Pair<Double, Double>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out[o.getString("market")] =
                o.getDouble("trade_price") to o.getDouble("signed_change_rate") * 100.0
        }
        return out
    }

    private fun formatCoin(market: String, price: Double): String = when {
        market.startsWith("KRW-") -> when {
            price >= 100 -> fmt(price, "#,##0")
            price >= 1 -> fmt(price, "#,##0.##")
            else -> fmt(price, "0.####")
        }
        market.startsWith("BTC-") -> fmt(price, "0.00000000")
        price >= 1 -> fmt(price, "#,##0.00")
        else -> fmt(price, "0.000000")
    }

    // ---------------- 야후 ----------------

    private fun fetchYahoo(symbol: String): Yahoo {
        val url = YAHOO + URLEncoder.encode(symbol, "UTF-8") + "?interval=1d&range=1d"
        val meta = JSONObject(httpGet(url))
            .getJSONObject("chart")
            .getJSONArray("result")
            .getJSONObject(0)
            .getJSONObject("meta")
        val price = meta.getDouble("regularMarketPrice")
        var prev = meta.optDouble("previousClose", Double.NaN)
        if (prev.isNaN() || prev == 0.0) prev = meta.optDouble("chartPreviousClose", Double.NaN)
        val pct = if (prev.isNaN() || prev == 0.0) null else (price - prev) / prev * 100.0
        return Yahoo(price, pct?.takeIf { it.isFinite() })
    }

    // ---------------- 한국 주식 ----------------

    private fun fetchKr(key: String, code: String, label: String?): Quote {
        try {
            val j = JSONObject(httpGet("$NAVER$code/basic"))
            val price = num(j.optString("closePrice")) ?: throw IOException("가격 없음")
            val diff = num(j.optString("compareToPreviousClosePrice"))
            val dir = j.optJSONObject("compareToPreviousPrice")?.optString("name").orEmpty()
            var pct = num(j.optString("fluctuationsRatio"))?.let { abs(it) }
            val falling = (diff != null && diff < 0) || dir.contains("FALL") || dir == "LOWER_LIMIT"
            if (pct != null && falling) pct = -pct
            val name = label ?: j.optString("stockName").ifBlank { code }
            return Quote(key, name, fmt(price, "#,##0"), pct)
        } catch (e: Exception) {
            // 네이버가 막히면 야후로: 코스피(.KS) → 코스닥(.KQ)
            val y = runCatching { fetchYahoo("$code.KS") }.getOrNull() ?: fetchYahoo("$code.KQ")
            return Quote(key, label ?: code, fmt(y.price, "#,##0"), y.pct)
        }
    }

    // ---------------- 공통 ----------------

    private fun num(s: String?): Double? =
        s?.replace(",", "")?.replace("+", "")?.replace("%", "")?.trim()?.toDoubleOrNull()

    private fun fmt(v: Double, pattern: String): String =
        DecimalFormat(pattern, DecimalFormatSymbols(Locale.US)).format(v)

    private fun httpGet(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 5_000
        conn.readTimeout = 5_000
        conn.setRequestProperty("User-Agent", UA)
        conn.setRequestProperty("Accept", "application/json, text/plain, */*")
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

package com.sise.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 앱 아이콘을 누르면 나오는 종목 설정 화면 */
class MainActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val fields by lazy {
        mapOf(
            Prefs.KEY_COINS to findViewById<EditText>(R.id.coins),
            Prefs.KEY_US to findViewById<EditText>(R.id.us),
            Prefs.KEY_KR to findViewById<EditText>(R.id.kr),
            Prefs.KEY_FX to findViewById<EditText>(R.id.fx),
        )
    }
    private val status by lazy { findViewById<TextView>(R.id.status) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        for ((key, field) in fields) field.setText(Prefs.get(this, key))
        showStatus()

        findViewById<Button>(R.id.save).setOnClickListener { saveAndRefresh() }
        findViewById<Button>(R.id.pin).setOnClickListener { pinWidget() }
        findViewById<Button>(R.id.battery).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun saveAndRefresh() {
        for ((key, field) in fields) Prefs.set(this, key, field.text.toString())
        PriceWorker.schedule(this)
        status.text = getString(R.string.updating)
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { Updater.refresh(applicationContext) }
            }
            result.exceptionOrNull()?.let {
                Toast.makeText(this@MainActivity, it.message ?: "갱신 실패", Toast.LENGTH_LONG).show()
            }
            showStatus()
        }
    }

    /** 마지막 갱신 시각과 실패한 종목 표시 */
    private fun showStatus() {
        val last = QuoteCache.lastUpdated(this)
        if (last == 0L) {
            status.text = "아직 받아온 시세가 없어요. 저장 버튼을 눌러 주세요."
            return
        }
        val quotes = QuoteCache.load(this)
        val failed = quotes.filter { it.stale }.map { it.name }
        val time = SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(Date(last))
        val sb = StringBuilder("마지막 갱신 $time · ${quotes.size}개 종목")
        if (failed.isNotEmpty()) {
            sb.append("\n못 받은 종목: ").append(failed.joinToString(", "))
            sb.append("\n(코드가 맞는지 확인해 주세요)")
        }
        status.text = sb.toString()
    }

    private fun pinWidget() {
        val mgr = getSystemService(AppWidgetManager::class.java)
        if (mgr != null && mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(ComponentName(this, PriceWidget::class.java), null, null)
        } else {
            Toast.makeText(
                this,
                "홈 화면 빈 곳을 길게 누르고 › 위젯 › 시세 위젯을 추가하세요",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}

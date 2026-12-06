package com.sahil.nusa

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import org.json.JSONTokener

class TrackerWebViewActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var tvSyncStatus: TextView
    private lateinit var btnExtractSync: Button
    private lateinit var btnBack: TextView
    private lateinit var btnRawDebug: TextView
    private lateinit var taskStorage: TaskStorage

    private val handler = Handler(Looper.getMainLooper())
    private var isPollingActive = false

    private val scraperJs = """
        (function() {
          const bodyText = document.body ? document.body.innerText : "";
          const lines = bodyText.split('\n').map(l => l.trim()).filter(l => l.length > 0);
          let hoursLeft = "";
          const tasks = [];
          let section = "HEADER";
          let pendingSubject = "";
          let pendingIsOverdue = false;

          for (let i = 0; i < lines.length; i++) {
            const line = lines[i];
            if (line.includes("left of") && line.includes("today")) {
              hoursLeft = line;
            }
            if (line === "TODAY'S CLASSES") {
              section = "TODAY";
              continue;
            }
            if (line === "LEFT OVER FROM BEFORE") {
              section = "OVERDUE";
              continue;
            }
            if (line === "DONE TODAY") {
              break;
            }
            if (section === "TODAY" || section === "OVERDUE") {
              if (line.includes("·") && (line.includes("Sir") || line.includes("Ma'am") || line.includes("CHEMISTRY") || line.includes("PHYSICS") || line.includes("BOTANY") || line.includes("ZOOLOGY") || line.includes("MATH"))) {
                pendingSubject = line.split("·")[0].trim();
                pendingIsOverdue = (section === "OVERDUE");
              } else if (/^(\d+\s*:|DPP\s*\d+)/i.test(line)) {
                tasks.push({
                  subject: pendingSubject || (section === "OVERDUE" ? "OVERDUE" : "TARGET"),
                  title: line,
                  tag: line.toUpperCase().startsWith("DPP") ? "DPP" : "LECTURE",
                  isOverdue: pendingIsOverdue || section === "OVERDUE"
                });
              }
            }
          }
          return JSON.stringify({ hoursLeft: hoursLeft, tasks: tasks, raw: lines.slice(0, 80).join("\n") });
        })();
    """.trimIndent()

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!isPollingActive) return
            runScraper(manual = false)
            handler.postDelayed(this, 3000L)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tracker_webview)

        taskStorage = TaskStorage(this)
        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        tvSyncStatus = findViewById(R.id.tvSyncStatus)
        btnExtractSync = findViewById(R.id.btnExtractSync)
        btnBack = findViewById(R.id.btnBack)
        btnRawDebug = findViewById(R.id.btnRawDebug)

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            userAgentString = settingsUserAgent()
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                CookieManager.getInstance().flush()
                startPeriodicScraping()
            }
        }

        btnBack.setOnClickListener { finish() }

        btnExtractSync.setOnClickListener {
            runScraper(manual = true)
        }

        btnRawDebug.setOnClickListener {
            showRawDebugDialog()
        }

        webView.loadUrl(taskStorage.getTrackerUrl())
    }

    private fun settingsUserAgent(): String {
        return webView.settings.userAgentString.replace("; wv", "")
    }

    private fun startPeriodicScraping() {
        isPollingActive = true
        handler.removeCallbacks(pollRunnable)
        handler.postDelayed(pollRunnable, 3000L)
    }

    private fun runScraper(manual: Boolean) {
        webView.evaluateJavascript(scraperJs) { rawResult ->
            if (rawResult.isNullOrBlank() || rawResult == "null") {
                if (manual) {
                    Toast.makeText(this, "Page not ready yet. Try again after login.", Toast.LENGTH_SHORT).show()
                }
                return@evaluateJavascript
            }

            try {
                val decoded = JSONTokener(rawResult).nextValue() as? String ?: rawResult
                val json = JSONObject(decoded)
                val hoursLeft = json.optString("hoursLeft", "").ifBlank { taskStorage.getHoursLeft() }
                val rawDump = json.optString("raw", "")
                val arr = json.optJSONArray("tasks")

                val parsedTasks = mutableListOf<StudyTask>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        parsedTasks.add(
                            StudyTask(
                                subject = obj.optString("subject", "TARGET"),
                                title = obj.optString("title", "Pending Task"),
                                tag = obj.optString("tag", "LECTURE"),
                                isOverdue = obj.optBoolean("isOverdue", false)
                            )
                        )
                    }
                }

                if (parsedTasks.isNotEmpty() || hoursLeft.contains("left of") || manual) {
                    val tasksToSave = if (parsedTasks.isNotEmpty()) parsedTasks else taskStorage.getTasks()
                    taskStorage.saveTrackerData(hoursLeft, tasksToSave, rawDump)
                    CookieManager.getInstance().flush()

                    val statusText = "Synced ${parsedTasks.size} tasks • $hoursLeft"
                    tvSyncStatus.text = statusText
                    if (manual) {
                        Toast.makeText(this, statusText, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                if (manual) {
                    Toast.makeText(this, "Parse error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showRawDebugDialog() {
        val scroll = ScrollView(this)
        val tv = TextView(this).apply {
            text = taskStorage.getRawDump()
            setPadding(40, 32, 40, 32)
            textSize = 12f
        }
        scroll.addView(tv)

        AlertDialog.Builder(this)
            .setTitle("Raw DOM Text Debug")
            .setView(scroll)
            .setPositiveButton("Close", null)
            .show()
    }

    override fun onPause() {
        super.onPause()
        isPollingActive = false
        handler.removeCallbacks(pollRunnable)
        CookieManager.getInstance().flush()
    }

    override fun onResume() {
        super.onResume()
        if (webView.progress == 100) {
            startPeriodicScraping()
        }
    }

    override fun onDestroy() {
        isPollingActive = false
        handler.removeCallbacksAndMessages(null)
        webView.destroy()
        super.onDestroy()
    }
}

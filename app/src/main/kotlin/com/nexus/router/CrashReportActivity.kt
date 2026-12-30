package com.nexus.router

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Dependency-free diagnostic activity (pure android.app.Activity in an isolated `:crash` process)
 * shown if an uncaught exception occurs, so any device/OEM issue yields an exact copyable log
 * instead of a silent crash to the launcher.
 */
class CrashReportActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val trace = intent.getStringExtra(EXTRA_TRACE).orEmpty().ifBlank { "No stack trace captured." }
        val header = buildString {
            appendLine("NEXUS Router Manager v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("---")
            append(trace)
        }

        val dp = resources.displayMetrics.density
        fun Int.dp(): Int = (this * dp).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0A0C0F"))
            setPadding(20.dp(), 48.dp(), 20.dp(), 24.dp())
        }

        val title = TextView(this).apply {
            text = "NEXUS Diagnostic Report"
            setTextColor(Color.parseColor("#FF5C72"))
            textSize = 20f
            setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val subtitle = TextView(this).apply {
            text = "An unexpected error occurred. Copy the diagnostic log below so it can be fixed immediately."
            setTextColor(Color.parseColor("#9BA7B4"))
            textSize = 13f
            setPadding(0, 6.dp(), 0, 14.dp())
        }

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 14.dp())
        }

        val copyBtn = Button(this).apply {
            text = "Copy Crash Log"
            setBackgroundColor(Color.parseColor("#00D4FF"))
            setTextColor(Color.parseColor("#0A0C0F"))
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("NEXUS Crash Log", header))
                Toast.makeText(this@CrashReportActivity, "Crash log copied to clipboard", Toast.LENGTH_SHORT).show()
            }
        }

        val restartBtn = Button(this).apply {
            text = "Restart App"
            setBackgroundColor(Color.parseColor("#1D2530"))
            setTextColor(Color.parseColor("#E6EEF8"))
            setOnClickListener {
                val launch = Intent(this@CrashReportActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(launch)
                finish()
            }
        }

        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = 8.dp()
        }
        val lp2 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = 8.dp()
        }
        buttonRow.addView(copyBtn, lp)
        buttonRow.addView(restartBtn, lp2)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#12161C"))
            setPadding(12.dp(), 12.dp(), 12.dp(), 12.dp())
        }

        val logView = TextView(this).apply {
            text = header
            setTextColor(Color.parseColor("#E6EEF8"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        scroll.addView(logView)

        root.addView(title)
        root.addView(subtitle)
        root.addView(buttonRow)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)
    }

    companion object {
        const val EXTRA_TRACE = "extra_crash_trace"

        fun launch(context: Context, throwable: Throwable) {
            runCatching {
                val trace = android.util.Log.getStackTraceString(throwable)
                    .ifBlank { "${throwable.javaClass.name}: ${throwable.message}" }
                val intent = Intent(context, CrashReportActivity::class.java).apply {
                    putExtra(EXTRA_TRACE, trace.take(12_000))
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TASK or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                }
                context.startActivity(intent)
            }
        }
    }
}

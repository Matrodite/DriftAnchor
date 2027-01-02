package com.driftanchor.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val bgExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeDialog: AlertDialog? = null

    private lateinit var statusBtn: TextView
    private lateinit var statsTv: TextView
    private lateinit var permUsageBtn: TextView
    private lateinit var permOverlayBtn: TextView
    private lateinit var permNotifBtn: TextView
    private lateinit var pillToggleBtn: TextView
    private lateinit var appsCountTv: TextView
    private lateinit var menuPreviewTv: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val scroll = ScrollView(this).apply {
            setBackgroundColor(UiColors.BG)
            clipToPadding = false
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(root)

        ViewCompat.setOnApplyWindowInsetsListener(scroll) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.setPadding(
                dp(20) + bars.left,
                dp(20) + bars.top,
                dp(20) + bars.right,
                dp(28) + bars.bottom
            )
            insets
        }

        root.addView(TextView(this).apply {
            text = "DriftAnchor"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiColors.TEXT_PRIMARY)
        })
        root.addView(TextView(this).apply {
            text = "App-switch & time-blindness support for AuDHD brains"
            textSize = 13f
            setTextColor(UiColors.TEXT_MUTED)
            setPadding(0, dp(4), 0, dp(18))
        })

        statusBtn = makeButton("", UiColors.SAGE, UiColors.SAGE_DARK_TEXT) { toggleService() }
        root.addView(statusBtn)
        root.addView(spacer(12))

        statsTv = TextView(this).apply {
            textSize = 14f
            setTextColor(UiColors.SAND)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = cardBg()
        }
        root.addView(statsTv)
        root.addView(spacer(18))

        root.addView(sectionTitle("1. Required Phone Permissions"))
        root.addView(TextView(this).apply {
            text = "If Android grays out a permission as 'Restricted', open App Info → ⋮ (top right) → Allow restricted settings."
            textSize = 12f
            setTextColor(UiColors.TEXT_MUTED)
            setPadding(0, 0, 0, dp(8))
        })

        permUsageBtn = makeButton("Usage Access", UiColors.CARD, UiColors.TEXT_PRIMARY) {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        permOverlayBtn = makeButton("Display Over Other Apps", UiColors.CARD, UiColors.TEXT_PRIMARY) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        permNotifBtn = makeButton("Notifications", UiColors.CARD, UiColors.TEXT_PRIMARY) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
            }
        }

        root.addView(permUsageBtn)
        root.addView(spacer(8))
        root.addView(permOverlayBtn)
        root.addView(spacer(8))
        root.addView(permNotifBtn)
        root.addView(spacer(18))

        root.addView(sectionTitle("2. Loop & Time-Blindness Tuning"))
        val tuningCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = cardBg()
        }

        val switchLabel = TextView(this).apply {
            setTextColor(UiColors.TEXT_PRIMARY)
            textSize = 14f
        }
        fun updateSwitchLabel() {
            switchLabel.text = "Pause after ${Prefs.getSwitchThreshold(this)} app switches in ${Prefs.getWindowMinutes(this)} mins"
        }
        updateSwitchLabel()
        tuningCard.addView(switchLabel)

        tuningCard.addView(SeekBar(this).apply {
            max = 4
            progress = (Prefs.getSwitchThreshold(this@MainActivity) - 2).coerceIn(0, 4)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    Prefs.setSwitchThreshold(this@MainActivity, p + 2)
                    updateSwitchLabel()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        tuningCard.addView(spacer(10))

        val pingLabel = TextView(this).apply {
            setTextColor(UiColors.TEXT_PRIMARY)
            textSize = 14f
        }
        fun updatePingLabel() {
            val m = Prefs.getPingMinutes(this)
            pingLabel.text = if (m == 0) "Time-awareness haptic ping: Off" else "Gentle haptic ping every $m mins"
        }
        updatePingLabel()
        tuningCard.addView(pingLabel)

        tuningCard.addView(SeekBar(this).apply {
            max = 4
            progress = (Prefs.getPingMinutes(this@MainActivity) / 5).coerceIn(0, 4)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    Prefs.setPingMinutes(this@MainActivity, p * 5)
                    updatePingLabel()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    if (Prefs.getPingMinutes(this@MainActivity) > 0) {
                        triggerHapticPing(this@MainActivity)
                    }
                }
            })
        })
        tuningCard.addView(spacer(10))

        val sessionLimits = listOf(0, 15, 20, 25, 30, 45)
        val sessionLimitLabel = TextView(this).apply {
            setTextColor(UiColors.TEXT_PRIMARY)
            textSize = 14f
        }
        fun updateSessionLimitLabel() {
            val m = Prefs.getSessionLimitMinutes(this)
            sessionLimitLabel.text = if (m == 0) "Long-session check-in: Off" else "Long-session check-in after ${m} mins"
        }
        updateSessionLimitLabel()
        tuningCard.addView(sessionLimitLabel)

        tuningCard.addView(SeekBar(this).apply {
            max = sessionLimits.lastIndex
            val cur = Prefs.getSessionLimitMinutes(this@MainActivity)
            progress = sessionLimits.indexOf(cur).let { if (it >= 0) it else sessionLimits.indexOf(25) }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    Prefs.setSessionLimitMinutes(this@MainActivity, sessionLimits[p.coerceIn(0, sessionLimits.lastIndex)])
                    updateSessionLimitLabel()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        tuningCard.addView(spacer(10))

        pillToggleBtn = makeButton("", Color.parseColor("#263037"), UiColors.SAND) {
            Prefs.setPillEnabled(this, !Prefs.isPillEnabled(this))
            refreshUI()
        }
        tuningCard.addView(pillToggleBtn)

        root.addView(tuningCard)
        root.addView(spacer(18))

        root.addView(sectionTitle("3. Apps in My Ping-Pong Rotation"))
        appsCountTv = makeButton("Choose Trigger Apps", UiColors.CARD, UiColors.TEXT_PRIMARY) {
            openTriggerAppsDialog()
        }
        root.addView(appsCountTv)
        root.addView(spacer(18))

        root.addView(sectionTitle("4. My Dopamine Menu"))
        menuPreviewTv = makeButton("Edit Dopamine Starters", UiColors.CARD, UiColors.TEXT_PRIMARY) {
            openDopamineMenuDialog()
        }
        root.addView(menuPreviewTv)
        root.addView(spacer(18))

        root.addView(makeButton("▶  Preview Pattern Pause Overlay Now", Color.parseColor("#2A3531"), UiColors.SAGE) {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Grant 'Display Over Other Apps' first!", Toast.LENGTH_SHORT).show()
            } else {
                Prefs.setEnabled(this, true)
                ContextCompat.startForegroundService(this, Intent(this, MonitorService::class.java).apply {
                    action = MonitorService.ACTION_TEST_PAUSE
                })
                refreshUI()
            }
        })

        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        refreshUI()
        if (Prefs.isEnabled(this) && Prefs.hasUsageStatsPermission(this) && Settings.canDrawOverlays(this)) {
            ContextCompat.startForegroundService(this, Intent(this, MonitorService::class.java))
        }
    }

    override fun onDestroy() {
        activeDialog?.dismiss()
        activeDialog = null
        bgExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun toggleService() {
        val turningOn = !Prefs.isEnabled(this)
        if (turningOn) {
            if (!Prefs.hasUsageStatsPermission(this) || !Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Please grant Usage Access and Display Over Apps first.", Toast.LENGTH_LONG).show()
                return
            }
            Prefs.setEnabled(this, true)
            ContextCompat.startForegroundService(this, Intent(this, MonitorService::class.java))
        } else {
            Prefs.setEnabled(this, false)
            stopService(Intent(this, MonitorService::class.java))
        }
        refreshUI()
    }

    private fun refreshUI() {
        val active = Prefs.isEnabled(this)
        statusBtn.text = if (active) "●  Protection ACTIVE (Tap to Pause)" else "○  Protection PAUSED (Tap to Start)"
        statusBtn.background = pillDrawable(if (active) UiColors.SAGE else Color.parseColor("#363F46"))
        statusBtn.setTextColor(if (active) UiColors.SAGE_DARK_TEXT else UiColors.TEXT_PRIMARY)

        statsTv.text = "Today's neutral snapshot:  ${Prefs.getTodayScrollMinutes(this)}m in loop apps  •  ${Prefs.getTodaySwitches(this)} app hops"

        val hasUsage = Prefs.hasUsageStatsPermission(this)
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true

        permUsageBtn.text = (if (hasUsage) "✓  " else "Tap to grant:  ") + "Usage Access (Detects app switches)"
        permUsageBtn.background = pillDrawable(if (hasUsage) UiColors.OK_BG else UiColors.WARN_BG)

        permOverlayBtn.text = (if (hasOverlay) "✓  " else "Tap to grant:  ") + "Display Over Apps (Time pill & pause)"
        permOverlayBtn.background = pillDrawable(if (hasOverlay) UiColors.OK_BG else UiColors.WARN_BG)

        permNotifBtn.text = (if (hasNotif) "✓  " else "Tap to grant:  ") + "Notifications (Keeps watch alive)"
        permNotifBtn.background = pillDrawable(if (hasNotif) UiColors.OK_BG else UiColors.WARN_BG)

        pillToggleBtn.text = if (Prefs.isPillEnabled(this)) {
            "Floating Time Pill: ON (tap pill anytime to open app)"
        } else {
            "Floating Time Pill: OFF"
        }

        appsCountTv.text = "Choose Trigger Apps (${Prefs.getTriggerApps(this).size} selected)"
        menuPreviewTv.text = "Edit Dopamine Starters (${Prefs.getDopamineMenu(this).size} saved)"
    }

    private fun openTriggerAppsDialog() {
        appsCountTv.text = "Loading installed apps..."
        bgExecutor.execute {
            val pm = packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
            val installed = resolved
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != packageName }
                .map { it.packageName to pm.getApplicationLabel(it).toString() }
                .sortedWith(compareByDescending<Pair<String, String>> {
                    Prefs.DEFAULT_TRIGGER_PACKAGES.contains(it.first)
                }.thenBy { it.second.lowercase() })

            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                refreshUI()
                val current = Prefs.getTriggerApps(this).toMutableSet()
                val labels = installed.map { it.second }.toTypedArray()
                val checked = installed.map { current.contains(it.first) }.toBooleanArray()

                activeDialog?.dismiss()
                activeDialog = AlertDialog.Builder(this)
                    .setTitle("Select Loop / Trigger Apps")
                    .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                        val pkg = installed[which].first
                        if (isChecked) current.add(pkg) else current.remove(pkg)
                    }
                    .setPositiveButton("Save") { _, _ ->
                        Prefs.setTriggerApps(this, current)
                        refreshUI()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
    }

    private fun openDopamineMenuDialog() {
        val items = Prefs.getDopamineMenu(this).toMutableList()
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }

        val input = EditText(this).apply {
            hint = "Add a 2-min starter (e.g., Grab iced tea)"
        }
        listLayout.addView(input)

        val hintTv = TextView(this).apply {
            text = "Tap any item below to remove it:"
            textSize = 12f
            setTextColor(UiColors.TEXT_MUTED)
            setPadding(0, dp(12), 0, dp(6))
        }
        listLayout.addView(hintTv)

        val scrollItems = ScrollView(this)
        val itemsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollItems.addView(itemsContainer)
        listLayout.addView(scrollItems, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(220)
        ))

        fun renderItems() {
            itemsContainer.removeAllViews()
            items.forEachIndexed { index, item ->
                val row = TextView(this).apply {
                    text = "✕   $item"
                    textSize = 14f
                    setTextColor(UiColors.TEXT_PRIMARY)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = pillDrawable(UiColors.CARD)
                    setOnClickListener {
                        if (items.size <= 1) {
                            Toast.makeText(this@MainActivity, "Keep at least 1 starter!", Toast.LENGTH_SHORT).show()
                        } else {
                            items.removeAt(index)
                            Prefs.setDopamineMenu(this@MainActivity, items)
                            refreshUI()
                            renderItems()
                        }
                    }
                }
                itemsContainer.addView(row)
                itemsContainer.addView(spacer(6))
            }
        }
        renderItems()

        activeDialog?.dismiss()
        activeDialog = AlertDialog.Builder(this)
            .setTitle("My Dopamine Menu")
            .setView(listLayout)
            .setPositiveButton("Add Starter") { _, _ ->
                val txt = input.text.toString().trim()
                if (txt.isNotEmpty()) {
                    items.add(0, txt)
                    Prefs.setDopamineMenu(this, items)
                    refreshUI()
                }
            }
            .setNeutralButton("Reset Defaults") { _, _ ->
                Prefs.setDopamineMenu(this, Prefs.DEFAULT_DOPAMINE_MENU)
                refreshUI()
            }
            .setNegativeButton("Done", null)
            .show()
    }

    private fun sectionTitle(title: String) = TextView(this).apply {
        text = title
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(UiColors.SAGE)
        setPadding(0, 0, 0, dp(8))
    }

    private fun makeButton(label: String, bgColor: Int, textColor: Int, onClick: () -> Unit) =
        TextView(this).apply {
            text = label
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = pillDrawable(bgColor)
            setOnClickListener { onClick() }
        }

    private fun pillDrawable(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(14).toFloat()
        setColor(color)
    }

    private fun cardBg() = GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        setColor(UiColors.CARD)
    }

    private fun spacer(dpHeight: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(dpHeight))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}

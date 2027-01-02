package com.driftanchor.app

import android.app.AppOpsManager
import android.content.Context
import android.graphics.Color
import android.media.AudioAttributes
import android.os.Build
import android.os.Process
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object UiColors {
    val BG = Color.parseColor("#121619")
    val CARD = Color.parseColor("#1D2328")
    val CARD_ALT = Color.parseColor("#2A333A")
    val BORDER = Color.parseColor("#323D45")
    val SAGE = Color.parseColor("#7FA99B")
    val SAGE_DARK_TEXT = Color.parseColor("#101614")
    val AMBER = Color.parseColor("#D8B979")
    val SAND = Color.parseColor("#E6D5B8")
    val TERRACOTTA = Color.parseColor("#D98A76")
    val TEXT_PRIMARY = Color.parseColor("#F1F5F3")
    val TEXT_MUTED = Color.parseColor("#8B9894")
    val OK_BG = Color.parseColor("#23362F")
    val WARN_BG = Color.parseColor("#382929")
    val EXIT_TEXT = Color.parseColor("#F2C6BC")
}

object Prefs {
    private const val PREF_NAME = "drift_anchor_prefs"

    val DEFAULT_TRIGGER_PACKAGES = setOf(
        "com.zhiliaoapp.musically",      // TikTok
        "com.ss.android.ugc.trill",      // TikTok (Global/Asia)
        "com.instagram.android",         // Instagram
        "com.reddit.frontpage",          // Reddit
        "com.google.android.youtube",    // YouTube
        "com.twitter.android",           // X / Twitter
        "com.facebook.katana",           // Facebook
        "com.instagram.barcelona",       // Threads
        "com.snapchat.android"           // Snapchat
    )

    val DEFAULT_DOPAMINE_MENU = listOf(
        "Drink 3 big sips of cold water",
        "Stand up & shake out hands for 20s",
        "Look out a window at something far away",
        "Put phone in another room for 5 mins",
        "Play 1 favorite comfort song",
        "Stretch neck & drop your shoulders"
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun hasUsageStatsPermission(ctx: Context): Boolean {
        val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("enabled", false)
    fun setEnabled(ctx: Context, value: Boolean) = prefs(ctx).edit().putBoolean("enabled", value).apply()

    fun getSwitchThreshold(ctx: Context): Int = prefs(ctx).getInt("switch_threshold", 3)
    fun setSwitchThreshold(ctx: Context, v: Int) = prefs(ctx).edit().putInt("switch_threshold", v).apply()

    fun getWindowMinutes(ctx: Context): Int = prefs(ctx).getInt("window_minutes", 5)

    fun getPingMinutes(ctx: Context): Int = prefs(ctx).getInt("ping_minutes", 10)
    fun setPingMinutes(ctx: Context, v: Int) = prefs(ctx).edit().putInt("ping_minutes", v).apply()

    fun getSessionLimitMinutes(ctx: Context): Int = prefs(ctx).getInt("session_limit_minutes", 25)
    fun setSessionLimitMinutes(ctx: Context, v: Int) = prefs(ctx).edit().putInt("session_limit_minutes", v).apply()

    fun isPillEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("pill_enabled", true)
    fun setPillEnabled(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("pill_enabled", v).apply()

    fun getPillCorner(ctx: Context, isLandscape: Boolean): Int {
        val key = if (isLandscape) "pill_corner_land" else "pill_corner_port"
        return prefs(ctx).getInt(key, 0).coerceIn(0, 3)
    }

    fun setPillCorner(ctx: Context, isLandscape: Boolean, corner: Int) {
        val key = if (isLandscape) "pill_corner_land" else "pill_corner_port"
        prefs(ctx).edit().putInt(key, corner.coerceIn(0, 3)).apply()
    }

    fun getTriggerApps(ctx: Context): Set<String> {
        return prefs(ctx).getStringSet("trigger_apps", null)?.toSet() ?: DEFAULT_TRIGGER_PACKAGES
    }

    fun setTriggerApps(ctx: Context, apps: Set<String>) {
        prefs(ctx).edit().putStringSet("trigger_apps", apps.toSet()).apply()
    }

    fun getDopamineMenu(ctx: Context): List<String> {
        val raw = prefs(ctx).getString("dopamine_menu", null) ?: return DEFAULT_DOPAMINE_MENU
        return raw.split("||").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { DEFAULT_DOPAMINE_MENU }
    }

    fun setDopamineMenu(ctx: Context, items: List<String>) {
        prefs(ctx).edit().putString("dopamine_menu", items.joinToString("||")).apply()
    }

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun ensureToday(ctx: Context) {
        val p = prefs(ctx)
        val today = todayKey()
        if (p.getString("stats_date", "") != today) {
            p.edit()
                .putString("stats_date", today)
                .putLong("today_scroll_ms", 0L)
                .putInt("today_switches", 0)
                .apply()
        }
    }

    fun addScrollTime(ctx: Context, deltaMs: Long) {
        if (deltaMs <= 0L) return
        ensureToday(ctx)
        val p = prefs(ctx)
        p.edit().putLong("today_scroll_ms", p.getLong("today_scroll_ms", 0L) + deltaMs).apply()
    }

    fun incrementSwitchCount(ctx: Context) {
        ensureToday(ctx)
        val p = prefs(ctx)
        p.edit().putInt("today_switches", p.getInt("today_switches", 0) + 1).apply()
    }

    fun getTodayScrollMinutes(ctx: Context): Long {
        ensureToday(ctx)
        return prefs(ctx).getLong("today_scroll_ms", 0L) / 60_000L
    }

    fun getTodaySwitches(ctx: Context): Int {
        ensureToday(ctx)
        return prefs(ctx).getInt("today_switches", 0)
    }
}

fun triggerHapticPing(ctx: Context) {
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (!vibrator.hasVibrator()) return

        val timings = longArrayOf(0, 180, 120, 180)
        val effect = if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(timings, intArrayOf(0, 255, 0, 255), -1)
        } else {
            VibrationEffect.createWaveform(timings, -1)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_NOTIFICATION)
                .build()
            vibrator.vibrate(effect, attrs)
        } else {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .build()
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, attrs)
        }
    } catch (_: Exception) {
    }
}

package com.sahil.nusa

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StudyTask(
    val subject: String,
    val title: String,
    val tag: String,
    val isOverdue: Boolean
)

data class DockSettings(
    val xOffsetDp: Int = 0,
    val yOffsetDp: Int = 4,
    val idleWidthDp: Int = 148,
    val idleHeightDp: Int = 34,
    val cornerRadiusDp: Int = 24,
    val bgColorHex: String = "#0D1117",
    val bgAlpha: Int = 230,
    val borderColorHex: String = "#30363D",
    val borderWidthDp: Float = 1.5f,
    val accentColorHex: String = "#7AD6FF",
    val showCurrentApp: Boolean = true
)

class TaskStorage(context: Context) {
    private val prefs = context.getSharedPreferences("nusa_prefs", Context.MODE_PRIVATE)

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun saveTrackerData(hoursLeft: String, tasks: List<StudyTask>, rawDump: String) {
        val arr = JSONArray()
        tasks.forEach { t ->
            arr.put(JSONObject().apply {
                put("subject", t.subject)
                put("title", t.title)
                put("tag", t.tag)
                put("isOverdue", t.isOverdue)
            })
        }
        prefs.edit()
            .putString("hours_left", hoursLeft)
            .putString("tasks_json", arr.toString())
            .putString("raw_dump", rawDump)
            .putLong("last_sync", System.currentTimeMillis())
            .apply()
    }

    fun getHoursLeft(): String = prefs.getString("hours_left", "16h 48m left") ?: "16h 48m left"

    fun getRawDump(): String = prefs.getString("raw_dump", "No raw dump captured yet.") ?: ""

    fun getLastSyncTimestamp(): Long = prefs.getLong("last_sync", 0L)

    fun getTasks(): List<StudyTask> {
        val raw = prefs.getString("tasks_json", "[]") ?: "[]"
        val arr = JSONArray(raw)
        val list = mutableListOf<StudyTask>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                StudyTask(
                    subject = o.optString("subject", "STUDY"),
                    title = o.optString("title", "Pending Target"),
                    tag = o.optString("tag", "LECTURE"),
                    isOverdue = o.optBoolean("isOverdue", false)
                )
            )
        }
        return list
    }

    fun addManualTask(subject: String, title: String) {
        val current = getTasks().toMutableList()
        current.add(0, StudyTask(subject.uppercase(Locale.US), title, "TARGET", false))
        saveTrackerData(getHoursLeft(), current, getRawDump())
    }

    fun addDistractionSeconds(sec: Long) {
        val k = "distract_${todayKey()}"
        prefs.edit().putLong(k, prefs.getLong(k, 0L) + sec).apply()
    }

    fun addStudySeconds(sec: Long) {
        val k = "study_${todayKey()}"
        prefs.edit().putLong(k, prefs.getLong(k, 0L) + sec).apply()
    }

    fun getTodayDistractionSeconds(): Long = prefs.getLong("distract_${todayKey()}", 0L)

    fun getTodayStudySeconds(): Long = prefs.getLong("study_${todayKey()}", 0L)

    fun addAppUsageSeconds(packageName: String, sec: Long) {
        if (packageName.isBlank()) return
        val k = "app_usage_${todayKey()}"
        val raw = prefs.getString(k, "{}") ?: "{}"
        val obj = try {
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
        obj.put(packageName, obj.optLong(packageName, 0L) + sec)
        prefs.edit().putString(k, obj.toString()).apply()
    }

    fun getTodayAppUsage(): List<Pair<String, Long>> {
        val k = "app_usage_${todayKey()}"
        val raw = prefs.getString(k, "{}") ?: "{}"
        val obj = try {
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
        val list = mutableListOf<Pair<String, Long>>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val pkg = keys.next()
            val secs = obj.optLong(pkg, 0L)
            if (secs > 0L) {
                list.add(pkg to secs)
            }
        }
        return list.sortedByDescending { it.second }
    }

    fun incrementEarlyQuit() {
        val k = "early_quit_${todayKey()}"
        prefs.edit().putInt(k, prefs.getInt(k, 0) + 1).apply()
    }

    fun incrementAngryHit() {
        val k = "angry_hit_${todayKey()}"
        prefs.edit().putInt(k, prefs.getInt(k, 0) + 1).apply()
    }

    fun getEarlyQuits(): Int = prefs.getInt("early_quit_${todayKey()}", 0)

    fun getAngryHits(): Int = prefs.getInt("angry_hit_${todayKey()}", 0)

    fun getTrackerUrl(): String =
        prefs.getString("tracker_url", "https://tracker360.pw.live/") ?: "https://tracker360.pw.live/"

    fun setTrackerUrl(url: String) {
        prefs.edit().putString("tracker_url", url.trim()).apply()
    }

    fun isExtraDistractionEnabled(): Boolean = prefs.getBoolean("extra_distractions", false)

    fun setExtraDistractionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("extra_distractions", enabled).apply()
    }

    fun isManualFocusActive(): Boolean = prefs.getBoolean("manual_focus_active", false)

    fun setManualFocusActive(active: Boolean) {
        prefs.edit().putBoolean("manual_focus_active", active).apply()
    }

    fun getDockSettings(): DockSettings {
        return DockSettings(
            xOffsetDp = prefs.getInt("dock_x_dp", 0),
            yOffsetDp = prefs.getInt("dock_y_dp", 4),
            idleWidthDp = prefs.getInt("dock_w_dp", 148),
            idleHeightDp = prefs.getInt("dock_h_dp", 34),
            cornerRadiusDp = prefs.getInt("dock_radius_dp", 24),
            bgColorHex = prefs.getString("dock_bg_hex", "#0D1117") ?: "#0D1117",
            bgAlpha = prefs.getInt("dock_bg_alpha", 230),
            borderColorHex = prefs.getString("dock_border_hex", "#30363D") ?: "#30363D",
            borderWidthDp = prefs.getFloat("dock_border_w_dp", 1.5f),
            accentColorHex = prefs.getString("dock_accent_hex", "#7AD6FF") ?: "#7AD6FF",
            showCurrentApp = prefs.getBoolean("dock_show_app", true)
        )
    }

    fun saveDockSettings(s: DockSettings) {
        prefs.edit()
            .putInt("dock_x_dp", s.xOffsetDp)
            .putInt("dock_y_dp", s.yOffsetDp)
            .putInt("dock_w_dp", s.idleWidthDp)
            .putInt("dock_h_dp", s.idleHeightDp)
            .putInt("dock_radius_dp", s.cornerRadiusDp)
            .putString("dock_bg_hex", s.bgColorHex)
            .putInt("dock_bg_alpha", s.bgAlpha)
            .putString("dock_border_hex", s.borderColorHex)
            .putFloat("dock_border_w_dp", s.borderWidthDp)
            .putString("dock_accent_hex", s.accentColorHex)
            .putBoolean("dock_show_app", s.showCurrentApp)
            .apply()
    }

    fun resetDockSettings() {
        saveDockSettings(DockSettings())
    }
}

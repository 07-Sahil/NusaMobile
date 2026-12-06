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
}

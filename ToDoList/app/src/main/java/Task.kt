package com.example.todolist

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

data class Task(
    var title: String,
    var isCompleted: Boolean = false,
    var category: String = "Personal",      // Work, Personal, Groceries, Study
    var date: String = getTodayDate(),      // Standard yyyy-MM-dd (Locale.US locked)
    var time: String? = null,               // Optional e.g. "08:30 AM"
    var duration: String? = null,           // Optional e.g. "45 min"
    var isTopFocus: Boolean = false,
    var reminderMillis: Long? = null,       // Exact alarm timestamp
    var completedAt: String? = null,        // Completion history timestamp
    val id: Int = generateUniqueId()
) {
    override fun toString(): String {
        return title
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("title", title)
            put("isCompleted", isCompleted)
            put("category", category)
            put("date", date)
            put("time", time ?: "")
            put("duration", duration ?: "")
            put("isTopFocus", isTopFocus)
            put("reminderMillis", reminderMillis ?: -1L)
            put("completedAt", completedAt ?: "")
        }
    }

    companion object {
        private val idCounter = AtomicInteger((System.currentTimeMillis() % 100000).toInt())

        fun generateUniqueId(): Int = idCounter.incrementAndGet()

        fun getTodayDate(): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        }

        fun fromJson(obj: JSONObject): Task {
            val rawTime = obj.optString("time", "")
            val rawDuration = obj.optString("duration", "")
            val rawReminder = obj.optLong("reminderMillis", -1L)
            val rawCompletedAt = obj.optString("completedAt", "")

            return Task(
                title = obj.optString("title", ""),
                isCompleted = obj.optBoolean("isCompleted", false),
                category = obj.optString("category", "Personal"),
                date = obj.optString("date", getTodayDate()),
                time = rawTime.ifEmpty { null },
                duration = rawDuration.ifEmpty { null },
                isTopFocus = obj.optBoolean("isTopFocus", false),
                reminderMillis = if (rawReminder > 0L) rawReminder else null,
                completedAt = rawCompletedAt.ifEmpty { null },
                id = obj.optInt("id", generateUniqueId())
            )
        }
    }
}
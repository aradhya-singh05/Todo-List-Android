package com.example.todolist

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray

class TaskBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val prefs = context.getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        val savedJson = prefs.getString("tasks_list", null) ?: return

        try {
            val loadedTasks = mutableListOf<Task>()
            val jsonArray = JSONArray(savedJson)
            for (i in 0 until jsonArray.length()) {
                loadedTasks.add(Task.fromJson(jsonArray.getJSONObject(i)))
            }
            ReminderScheduler.rescheduleAllPending(context, loadedTasks)
        } catch (_: Exception) {
            // Ignore malformed data on boot
        }
    }
}
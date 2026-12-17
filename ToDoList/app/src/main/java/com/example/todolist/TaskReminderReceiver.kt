package com.example.todolist

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TaskReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getIntExtra(ReminderScheduler.EXTRA_TASK_ID, 0)
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TASK_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: "Task Reminder"
        val category = intent.getStringExtra(ReminderScheduler.EXTRA_TASK_CATEGORY)
            ?.takeIf { it.isNotBlank() }
            ?: "Personal"
        val dueDate = intent.getStringExtra(ReminderScheduler.EXTRA_TASK_DUE_DATE)
            ?.takeIf { it.isNotBlank() }
            ?: Task.getTodayDate()

        if (taskId != 0 && !ReminderScheduler.isTaskPendingInPrefs(context, taskId)) {
            ReminderScheduler.cancelForTask(context, taskId)
            return
        }

        ReminderScheduler.showTaskNotification(
            context = context,
            taskId = taskId,
            title = title,
            category = category,
            dueDate = dueDate
        )
    }
}
package com.example.todolist

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object ReminderScheduler {

    const val EXTRA_TASK_ID = "extra_task_id"
    const val EXTRA_TASK_TITLE = "extra_task_title"
    const val EXTRA_TASK_CATEGORY = "extra_task_category"
    const val EXTRA_TASK_DUE_DATE = "extra_task_due_date"

    private const val PREFS_NAME = "ToDoPrefs"
    private const val KEY_REMINDER_VOLUME_PERCENT = "reminder_volume_percent"
    private const val KEY_REMINDER_DURATION_MS = "reminder_duration_ms"
    private const val CHANNEL_ID = "todo_task_bell_channel_v1"

    private var activeRingtone: Ringtone? = null
    private var stopHandler: Handler? = null
    private var stopRunnable: Runnable? = null

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val soundUri: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()

                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Task Bell Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Sound alerts for task reminders"
                    enableVibration(true)
                    setSound(soundUri, attrs)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun getSavedVolumePercent(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_REMINDER_VOLUME_PERCENT, 70).coerceIn(0, 100)
    }

    fun saveVolumePercent(context: Context, percent: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_REMINDER_VOLUME_PERCENT, percent.coerceIn(0, 100)).apply()
    }

    fun getSavedDurationMs(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_REMINDER_DURATION_MS, 3500L).coerceIn(1500L, 15000L)
    }

    fun saveDurationMs(context: Context, durationMs: Long) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_REMINDER_DURATION_MS, durationMs.coerceIn(1500L, 15000L)).apply()
    }

    fun computeTriggerMillis(task: Task): Long? {
        val timeStr = task.time?.trim().orEmpty()
        if (timeStr.isEmpty()) return null

        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsedDate = try {
            dateFormat.parse(task.date)
        } catch (_: Exception) {
            null
        } ?: return null

        val dateCal = Calendar.getInstance().apply { time = parsedDate }

        val timePatterns = listOf("hh:mm a", "h:mm a", "HH:mm")
        var parsedTimeCal: Calendar? = null
        for (pattern in timePatterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                val d = sdf.parse(timeStr)
                if (d != null) {
                    parsedTimeCal = Calendar.getInstance().apply { time = d }
                    break
                }
            } catch (_: Exception) {
            }
        }
        parsedTimeCal ?: return null

        val target = Calendar.getInstance().apply {
            set(Calendar.YEAR, dateCal.get(Calendar.YEAR))
            set(Calendar.MONTH, dateCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, dateCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, parsedTimeCal.get(Calendar.HOUR_OF_DAY))
            set(Calendar.MINUTE, parsedTimeCal.get(Calendar.MINUTE))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (target.timeInMillis <= System.currentTimeMillis()) {
            return null
        }
        return target.timeInMillis
    }

    fun scheduleForTask(context: Context, task: Task): Boolean {
        if (task.isCompleted) {
            cancelForTask(context, task.id)
            return false
        }
        val triggerAtMillis = computeTriggerMillis(task) ?: return false
        return scheduleAtMillis(
            context = context,
            taskId = task.id,
            taskTitle = task.title,
            category = task.category,
            dueDate = task.date,
            triggerAtMillis = triggerAtMillis
        )
    }

    fun scheduleAtMillis(
        context: Context,
        taskId: Int,
        taskTitle: String,
        category: String,
        dueDate: String,
        triggerAtMillis: Long
    ): Boolean {
        if (triggerAtMillis <= System.currentTimeMillis()) return false

        ensureNotificationChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildAlarmPendingIntent(
            context = context,
            taskId = taskId,
            taskTitle = taskTitle,
            category = category,
            dueDate = dueDate
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!alarmManager.canScheduleExactAlarms()) {
                try {
                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {
                }
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
                return true
            }
        }

        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtMillis,
            pendingIntent
        )
        return true
    }

    fun cancelForTask(context: Context, taskId: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildAlarmPendingIntent(
            context = context,
            taskId = taskId,
            taskTitle = "",
            category = "",
            dueDate = ""
        )
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(taskId)
    }

    fun rescheduleAllFromPrefs(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("tasks_list", null) ?: return
        try {
            val loadedTasks = mutableListOf<Task>()
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                loadedTasks.add(Task.fromJson(arr.getJSONObject(i)))
            }
            rescheduleAllPending(context, loadedTasks)
        } catch (_: Exception) {
        }
    }

    fun rescheduleAllPending(context: Context, tasks: List<Task>) {
        for (task in tasks) {
            if (!task.isCompleted) {
                scheduleForTask(context, task)
            } else {
                cancelForTask(context, task.id)
            }
        }
    }

    fun isTaskPendingInPrefs(context: Context, taskId: Int): Boolean {
        return isTaskStillPendingInPrefs(context, taskId)
    }

    fun isTaskStillPendingInPrefs(context: Context, taskId: Int): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("tasks_list", null) ?: return true
        return try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                if (obj.optInt("id", -1) == taskId) {
                    return !obj.optBoolean("isCompleted", false)
                }
            }
            true
        } catch (_: Exception) {
            true
        }
    }

    fun showTaskNotification(
        context: Context,
        taskId: Int,
        title: String,
        category: String,
        dueDate: String = Task.getTodayDate()
    ) {
        triggerBellAndNotification(
            context = context,
            taskId = taskId,
            taskTitle = title,
            category = category,
            dueDate = dueDate
        )
    }

    fun triggerBellAndNotification(
        context: Context,
        taskId: Int,
        taskTitle: String,
        category: String,
        dueDate: String
    ) {
        if (taskId != 0 && !isTaskStillPendingInPrefs(context, taskId)) {
            cancelForTask(context, taskId)
            return
        }

        ensureNotificationChannel(context)
        val appContext = context.applicationContext
        val durationMs = getSavedDurationMs(appContext)
        val volumePercent = getSavedVolumePercent(appContext)

        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "ToDoList:ReminderWakeLock_$taskId"
        )
        try {
            wakeLock.acquire(durationMs + 2000L)
        } catch (_: Exception) {
        }

        val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            appContext,
            taskId + 50000,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cleanTitle = taskTitle.ifBlank { "Task Reminder" }
        val cleanCategory = category.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
        val cleanDate = dueDate.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
        val bodyText = "$cleanTitle$cleanCategory$cleanDate"

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Reminder")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPendingIntent)
            .setAutoCancel(true)
            .build()

        val notificationManager =
            appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(taskId, notification)

        playBellForDuration(appContext, volumePercent, durationMs) {
            if (wakeLock.isHeld) {
                try {
                    wakeLock.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun playBellForDuration(
        context: Context,
        volumePercent: Int,
        durationMs: Long,
        onFinished: () -> Unit
    ) {
        stopActiveBell()

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val previousAlarmVol = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        val maxAlarmVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)

        if (maxAlarmVol > 0) {
            val targetVol = ((volumePercent / 100f) * maxAlarmVol)
                .toInt()
                .coerceIn(0, maxAlarmVol)
            try {
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
            } catch (_: SecurityException) {
            }
        }

        val soundUri: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        val ringtone = RingtoneManager.getRingtone(context, soundUri)?.apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                isLooping = true
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            } else {
                @Suppress("DEPRECATION")
                streamType = AudioManager.STREAM_ALARM
            }
            try {
                play()
            } catch (_: Exception) {
            }
        }
        activeRingtone = ringtone

        val handler = Handler(Looper.getMainLooper())
        stopHandler = handler
        val runnable = Runnable {
            stopActiveBell()
            if (maxAlarmVol > 0) {
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, previousAlarmVol, 0)
                } catch (_: SecurityException) {
                }
            }
            onFinished()
        }
        stopRunnable = runnable
        handler.postDelayed(runnable, durationMs)
    }

    fun stopActiveBell() {
        stopRunnable?.let { stopHandler?.removeCallbacks(it) }
        stopRunnable = null
        stopHandler = null
        try {
            activeRingtone?.let {
                if (it.isPlaying) {
                    it.stop()
                }
            }
        } catch (_: Exception) {
        }
        activeRingtone = null
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        taskId: Int,
        taskTitle: String,
        category: String,
        dueDate: String
    ): PendingIntent {
        val intent = Intent(context, TaskReminderReceiver::class.java).apply {
            action = "com.example.todolist.ACTION_TASK_REMINDER"
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TASK_TITLE, taskTitle)
            putExtra(EXTRA_TASK_CATEGORY, category)
            putExtra(EXTRA_TASK_DUE_DATE, dueDate)
        }
        return PendingIntent.getBroadcast(
            context,
            taskId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
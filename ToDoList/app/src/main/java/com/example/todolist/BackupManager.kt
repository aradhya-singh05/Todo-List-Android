package com.example.todolist

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File

object BackupManager {

    fun createBackupShareIntent(context: Context, tasks: List<Task>): Result<Intent> {
        return try {
            val jsonArray = JSONArray()
            for (task in tasks) {
                jsonArray.put(task.toJson())
            }

            val backupDir = File(context.cacheDir, "backups").apply { mkdirs() }
            val backupFile = File(backupDir, "todolist_backup_${Task.getTodayDate()}.json")
            backupFile.writeText(jsonArray.toString(2), Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                backupFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "To-Do List Backup (${Task.getTodayDate()})")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            Result.success(Intent.createChooser(shareIntent, "Export JSON Backup"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseTasksFromUri(context: Context, uri: Uri): Result<List<Task>> {
        return try {
            val rawText = context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            } ?: return Result.failure(IllegalStateException("Unable to read backup file"))

            val jsonArray = JSONArray(rawText)
            val restored = mutableListOf<Task>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                restored.add(Task.fromJson(obj))
            }
            Result.success(restored)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
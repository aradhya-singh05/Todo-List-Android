package com.example.todolist

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AiTaskHelper {

    private const val COOLDOWN_MS = 2500L
    private const val DAILY_FREE_CHAT_LIMIT = 2
    private var lastCallTimestamp = 0L

    // Cloud endpoint aur API key yahan set kar sakti ho (blank ho toh offline intelligence automatically kaam karegi)
    private const val CLOUD_ENDPOINT_URL = ""
    private const val API_KEY = ""

    data class CategorySuggestion(
        val taskId: Int,
        val currentTitle: String,
        val oldCategory: String,
        val newCategory: String,
        val reason: String
    )

    data class AssistantResult(
        val reply: String,
        val suggestedNewTaskTitle: String? = null,
        val suggestedNewTaskCategory: String? = null,
        val suggestedCompleteTaskQuery: String? = null,
        val triggerAutoCategorizePreview: Boolean = false
    )

    fun nowTimestampString(): String {
        return SimpleDateFormat("yyyy-MM-dd hh:mm a", Locale.US).format(Date())
    }

    fun canTriggerCloud(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastCallTimestamp < COOLDOWN_MS) return false
        lastCallTimestamp = now
        return true
    }

    fun getFreeChatsUsedToday(context: Context, todayDate: String): Int {
        val prefs = context.getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        val savedDate = prefs.getString("ai_quota_date", null)
        return if (savedDate == todayDate) {
            prefs.getInt("ai_free_chats_used", 0)
        } else {
            prefs.edit()
                .putString("ai_quota_date", todayDate)
                .putInt("ai_free_chats_used", 0)
                .apply()
            0
        }
    }

    fun isAiUnlocked(context: Context): Boolean {
        val prefs = context.getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        return prefs.getBoolean("ai_paid_unlocked", false)
    }

    fun setAiUnlocked(context: Context, unlocked: Boolean) {
        val prefs = context.getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("ai_paid_unlocked", unlocked).apply()
    }

    fun consumeChatQuotaOrCheck(context: Context, todayDate: String): Boolean {
        if (isAiUnlocked(context)) return true
        val used = getFreeChatsUsedToday(context, todayDate)
        if (used >= DAILY_FREE_CHAT_LIMIT) return false

        val prefs = context.getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("ai_quota_date", todayDate)
            .putInt("ai_free_chats_used", used + 1)
            .apply()
        return true
    }

    fun remainingFreeChatsToday(context: Context, todayDate: String): Int {
        if (isAiUnlocked(context)) return Int.MAX_VALUE
        val used = getFreeChatsUsedToday(context, todayDate)
        return (DAILY_FREE_CHAT_LIMIT - used).coerceAtLeast(0)
    }

    fun inferCategoryFromText(text: String): Pair<String, String> {
        val lower = text.lowercase()

        val studyKeywords = listOf(
            "study", "padh", "padhna", "पढ़", "पढ", "exam", "test", "quiz", "lecture", "notes",
            "chapter", "syllabus", "revise", "revision", "practice", "assignment",
            "homework", "project", "kotlin", "android", "c++", "dsa", "java", "c ",
            "coding", "code", "book", "किताब", "course", "unit", "semester", "bca"
        )
        if (studyKeywords.any { lower.contains(it) }) {
            return "Study" to "Study/learning/coding keywords mile"
        }

        val workKeywords = listOf(
            "work", "काम", "office", "ऑफिस", "meeting", "client", "report", "email", "mail", "call",
            "deadline", "submit", "presentation", "deck", "review", "task", "ticket",
            "deploy", "invoice", "manager", "team", "interview", "resume"
        )
        if (workKeywords.any { lower.contains(it) }) {
            return "Work" to "Work/office/deadline keywords mile"
        }

        val groceryKeywords = listOf(
            "grocery", "groceries", "milk", "doodh", "दूध", "sabzi", "सब्जी", "vegetable", "vegetables",
            "fruit", "fruits", "bread", "rice", "atta", "आटा", "dal", "दाल", "oil", "sugar", "tea",
            "coffee", "egg", "eggs", "supermarket", "kirana", "buy ", "kharid", "खरीद"
        )
        if (groceryKeywords.any { lower.contains(it) }) {
            return "Groceries" to "Grocery/shopping items keywords mile"
        }

        return "Personal" to "General personal routine/task"
    }

    fun buildAutoCategorySuggestions(tasks: List<Task>): List<CategorySuggestion> {
        return tasks.mapNotNull { task ->
            val (suggestedCat, reason) = inferCategoryFromText("${task.title}${task.duration ?: ""}")
            if (suggestedCat != task.category) {
                CategorySuggestion(
                    taskId = task.id,
                    currentTitle = task.title,
                    oldCategory = task.category,
                    newCategory = suggestedCat,
                    reason = reason
                )
            } else {
                null
            }
        }
    }

    suspend fun smartSplitOrCleanTasks(rawInput: String): Result<List<String>> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty task text"))
        }

        if (CLOUD_ENDPOINT_URL.isNotBlank() && API_KEY.isNotBlank()) {
            val cloudResult = tryCloudSplit(trimmed)
            if (cloudResult.isSuccess) {
                return cloudResult
            }
        }

        return Result.success(offlineRuleBasedSplit(trimmed))
    }

    fun offlineRuleBasedSplit(rawInput: String): List<String> {
        val normalized = rawInput
            .replace("\r\n", "\n")
            .replace(";", "\n")

        val pieces = normalized.lines()
            .flatMap { line ->
                if (line.contains(" and ") && line.length > 35) {
                    line.split(Regex("\\s+and\\s+", RegexOption.IGNORE_CASE))
                } else {
                    listOf(line)
                }
            }
            .map { piece ->
                piece.replace(Regex("^\\s*(?:\\d+[.)\\-,:]|[-*•])\\s*"), "")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
            .filter { it.isNotEmpty() }
            .map { clean ->
                clean.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                }
            }
            .distinct()

        return if (pieces.isNotEmpty()) pieces else listOf(rawInput.trim())
    }

    suspend fun askAssistant(
        question: String,
        selectedDate: String,
        dayTasks: List<Task>,
        allTasks: List<Task>,
        chatHistory: List<Pair<String, String>>
    ): AssistantResult {
        val q = question.trim()
        if (q.isEmpty()) {
            return AssistantResult(
                reply = "Koi bhi sawaal ya command poochho (Hindi, English, ya Hinglish mein)—jaise 'Kya padhne wala bacha hai?', 'Tasks auto categorize karo', 'Maine [task] kab khatam kiya tha?', ya bas apna mann halka kar lo."
            )
        }

        val lower = q.lowercase()

        // 1. Auto-categorize intent
        if (
            (lower.contains("categor") || lower.contains("category") || lower.contains("sort") || lower.contains("daal") || lower.contains("कैटेगरी")) &&
            (lower.contains("auto") || lower.contains("khud") || lower.contains("work") || lower.contains("study") || lower.contains("grocer") || lower.contains("kar") || lower.contains("कर"))
        ) {
            val suggestions = buildAutoCategorySuggestions(allTasks)
            if (suggestions.isEmpty()) {
                return AssistantResult(
                    reply = "Saare tasks pehle se hi sahi category mein lag rahe hain! Kisi task ko alag category mein move karna ho toh uska naam bata sakti ho."
                )
            }
            val preview = suggestions.take(8).joinToString("\n") {
                "• \"${it.currentTitle}\" : ${it.oldCategory} ->${it.newCategory}"
            }
            val moreNote = if (suggestions.size > 8) "\n(+${suggestions.size - 8} aur tasks)" else ""
            return AssistantResult(
                reply = "${suggestions.size} tasks ke liye auto-category suggestion mila:\n$preview$moreNote\n\nNeeche 'Apply Auto-Categories' dabakar ek saath update kar sakti ho.",
                triggerAutoCategorizePreview = true
            )
        }

        // 2. Completion history ("kab khatam kiya tha", "कब खत्म किया", "when did i finish/complete", "completed history")
        if (
            lower.contains("kab") || lower.contains("कब") || lower.contains("when") ||
            lower.contains("khatam") || lower.contains("खत्म") || lower.contains("complete") ||
            lower.contains("history") || lower.contains("इतिहास")
        ) {
            val completedList = allTasks.filter { it.isCompleted }
            val queryTopic = q
                .replace(
                    Regex("\\b(maine|main|ye|yeh|task|ko|kab|khatam|kiya|ki|tha|thi|the|when|did|i|finish|finished|complete|completed|history|batao|bata)\\b", RegexOption.IGNORE_CASE),
                    " "
                )
                .replace(Regex("(मैंने|मैं|यह|टास्क|को|कब|खत्म|किया|की|था|थी|थे|इतिहास|बताओ|बता)"), " ")
                .replace(Regex("[?.,!।]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            if (queryTopic.length >= 2) {
                val matches = completedList.filter { it.title.contains(queryTopic, ignoreCase = true) }
                if (matches.isNotEmpty()) {
                    val lines = matches.joinToString("\n") { task ->
                        val whenDone = task.completedAt ?: "Date ${task.date} (exact time recorded nahi tha)"
                        "• \"${task.title}\" [${task.category}] — khatam hua:$whenDone"
                    }
                    return AssistantResult(reply = "Completion History match:\n$lines")
                }
            }

            if (
                lower.contains("history") || lower.contains("इतिहास") ||
                ((lower.contains("khatam") || lower.contains("खत्म")) && queryTopic.length < 2) ||
                (lower.contains("complete") && queryTopic.length < 2)
            ) {
                if (completedList.isEmpty()) {
                    return AssistantResult(reply = "Abhi tak koi completed task history mein record nahi hua hai.")
                }
                val recent = completedList.takeLast(8).reversed().joinToString("\n") { task ->
                    val whenDone = task.completedAt ?: "Date ${task.date}"
                    "• \"${task.title}\" [${task.category}] —$whenDone"
                }
                return AssistantResult(reply = "Recent Completed Tasks (${completedList.size} total):\n$recent")
            }
        }

        // 3. Direct add / complete task commands
        val extractedAdd = extractAddTaskCommand(q)
        if (extractedAdd != null) {
            return AssistantResult(
                reply = "Naya task ready hai: \"${extractedAdd.first}\" [${extractedAdd.second}] ($selectedDate).\nNeeche 'Add Task' dabakar list mein jod sakti ho.",
                suggestedNewTaskTitle = extractedAdd.first,
                suggestedNewTaskCategory = extractedAdd.second
            )
        }

        val extractedComplete = extractCompleteTaskCommand(q)
        if (extractedComplete != null) {
            val matched = dayTasks.firstOrNull {
                !it.isCompleted && it.title.contains(extractedComplete, ignoreCase = true)
            } ?: allTasks.firstOrNull {
                !it.isCompleted && it.title.contains(extractedComplete, ignoreCase = true)
            }
            if (matched != null) {
                return AssistantResult(
                    reply = "Match mila: \"${matched.title}\" (${matched.date}).\nComplete mark karne ke liye 'Mark Done' dabao.",
                    suggestedCompleteTaskQuery = matched.title
                )
            }
        }

        // 4. Cloud AI if configured
        if (CLOUD_ENDPOINT_URL.isNotBlank() && API_KEY.isNotBlank()) {
            val cloudReply = tryCloudAssistant(q, selectedDate, dayTasks, allTasks, chatHistory)
            if (!cloudReply.isNullOrBlank()) {
                return AssistantResult(reply = cloudReply)
            }
        }

        // 5. Offline study guide + emotional support + task intelligence
        return AssistantResult(
            reply = offlineCompanionReply(q, selectedDate, dayTasks, allTasks)
        )
    }

    private fun extractAddTaskCommand(input: String): Pair<String, String>? {
        val lower = input.lowercase()
        val triggers = listOf("add task ", "new task ", "create task ", "task add karo ", "add ")
        val matchedPrefix = triggers.firstOrNull { lower.startsWith(it) } ?: return null
        var body = input.substring(matchedPrefix.length).trim()
        if (body.isEmpty()) return null

        var category: String? = null
        val catMatch = Regex("\\b(?:in|under|category)\\s+(work|personal|groceries|study)\\b", RegexOption.IGNORE_CASE)
            .find(body)
        if (catMatch != null) {
            category = catMatch.groupValues[1].replaceFirstChar { it.titlecase() }
            body = body.removeRange(catMatch.range).trim()
        }

        val cleanedTitle = body.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase() else it.toString()
        }.trim()

        if (cleanedTitle.isEmpty()) return null
        val finalCategory = category ?: inferCategoryFromText(cleanedTitle).first
        return cleanedTitle to finalCategory
    }

    private fun extractCompleteTaskCommand(input: String): String? {
        val lower = input.lowercase()
        if (
            !lower.contains("done") && !lower.contains("complete") &&
            !lower.contains("finish") && !lower.contains("khatam") && !lower.contains("खत्म")
        ) {
            return null
        }
        return input
            .replace(Regex("\\b(mark|set|make|task|ko|as|complete|completed|done|finish|finished|khatam|karo|do)\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("(टास्क|को|खत्म|करो)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .takeIf { it.length >= 2 }
    }

    private fun offlineCompanionReply(
        question: String,
        selectedDate: String,
        dayTasks: List<Task>,
        allTasks: List<Task>
    ): String {
        val lower = question.lowercase()

        // Emotional support / overwhelm / low energy
        val emotionalKeywords = listOf(
            "thak", "थक", "tired", "stressed", "stress", "overwhelm", "mann nahi", "man nahi",
            "मन नहीं", "sad", "उदास", "bored", "demotivate", "stuck", "pressure", "zyada kaam",
            "bahut kaam", "ज्यादा काम", "बहुत काम", "help", "मदद"
        )
        if (emotionalKeywords.any { lower.contains(it) }) {
            val dayPending = dayTasks.count { !it.isCompleted }
            val easiestOrFirst = dayTasks.firstOrNull { !it.isCompleted }
                ?: allTasks.firstOrNull { !it.isCompleted }
            val gentleNext = if (easiestOrFirst != null) {
                "\n\nAbhi sab kuch ek saath sochne ki zaroorat nahi hai. Bas ek chhota sa step lo: \"${easiestOrFirst.title}\". Agar 15–20 minute bhi de sako toh kaafi hai; na ho paaye toh thoda saans lo aur paani piyo."
            } else {
                "\n\nAbhi koi urgent pending task bhi nahi dikh raha—thoda rest karo aur khud ko pressure mat do."
            }
            return "Main yahan hoon, ghabrao mat. Kabhi-kabhi jab list ya din bhari lagta hai ($dayPending pending on $selectedDate), toh dimaag thak jaata hai—yeh bilkul normal hai.$gentleNext"
        }

        // Study guidance ("kya padhne wala bacha hai", "study guide", "पढ़ाई")
        if (
            lower.contains("padh") || lower.contains("पढ़") || lower.contains("study") ||
            lower.contains("guide") || lower.contains("revise") || lower.contains("exam") || lower.contains("notes")
        ) {
            val pendingStudyDay = dayTasks.filter {
                !it.isCompleted && (it.category.equals("Study", true) || inferCategoryFromText(it.title).first == "Study")
            }
            val pendingStudyAll = allTasks.filter {
                !it.isCompleted && (it.category.equals("Study", true) || inferCategoryFromText(it.title).first == "Study")
            }

            if (pendingStudyDay.isEmpty() && pendingStudyAll.isEmpty()) {
                return "Abhi koi pending study task bacha nahi hai! Agar naya topic padhna ho toh 'Add task revise ... in Study' likh kar add kar sakti ho."
            }

            val listToGuide = if (pendingStudyDay.isNotEmpty()) pendingStudyDay else pendingStudyAll
            val scopeLabel = if (pendingStudyDay.isNotEmpty()) selectedDate else "all dates"
            val bullets = listToGuide.take(4).joinToString("\n") { t ->
                val dur = t.duration?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                val time = t.time?.takeIf { it.isNotBlank() }?.let { " @ $it" } ?: ""
                "• ${t.title}$dur$time"
            }

            return "Study Guide ($scopeLabel — ${listToGuide.size} pending):\n$bullets\n\nKaise shuru karein:\n1. Sabse pehle ek hi topic uthao (multitask mat karo).\n2. 25–30 min focus se padho, phir 5 min break lo.\n3. Aakhir mein apne shabdon mein 3–4 lines mein revise karke dekho ki kitna yaad raha."
        }

        // Overdue check
        val overdue = allTasks.filter { !it.isCompleted && it.date < selectedDate }
        if (lower.contains("overdue") || lower.contains("purana") || lower.contains("pehle ka") || lower.contains("पुराना")) {
            if (overdue.isEmpty()) {
                return "$selectedDate se pehle ka koi overdue pending task nahi hai."
            }
            val list = overdue.take(8).joinToString("\n") {
                "• ${it.title} (${it.date},${it.category})"
            }
            return "Overdue pending tasks (${overdue.size}):\n$list"
        }

        // Pending check
        val total = dayTasks.size
        val pending = dayTasks.filter { !it.isCompleted }
        val completed = dayTasks.filter { it.isCompleted }
        val topFocus = dayTasks.filter { it.isTopFocus && !it.isCompleted }

        if (
            lower.contains("bacha") || lower.contains("बचा") || lower.contains("pending") ||
            lower.contains("remaining") || lower.contains("baki") || lower.contains("बाकी")
        ) {
            if (pending.isEmpty()) {
                return "Badhiya! $selectedDate ka koi pending task baki nahi hai (${completed.size}/$total done)."
            }
            val items = pending.joinToString("\n") { task ->
                val timePart = task.time?.takeIf { it.isNotBlank() }?.let { " @ $it" } ?: ""
                "• ${task.title}$timePart [${task.category}]"
            }
            return "Pending tasks ($selectedDate —${pending.size}/$total):\n$items"
        }

        // Top focus / next task
        if (
            lower.contains("focus") || lower.contains("priority") || lower.contains("pehla") ||
            lower.contains("first") || lower.contains("next") || lower.contains("पहला")
        ) {
            val chosen = if (topFocus.isNotEmpty()) topFocus else pending
            if (chosen.isEmpty()) {
                return if (total == 0) "$selectedDate ke liye abhi koi task nahi hai." else "$selectedDate ke saare$total tasks complete ho chuke hain!"
            }
            val items = chosen.take(4).joinToString("\n") {
                val timeStr = it.time?.takeIf { t -> t.isNotBlank() }?.let { t -> " @ $t" } ?: ""
                val durStr = it.duration?.takeIf { d -> d.isNotBlank() }?.let { d -> " ($d)" } ?: ""
                "• ${it.title}$timeStr$durStr [${it.category}]"
            }
            return "Recommended Focus ($selectedDate):\n$items"
        }

        // Default overview
        if (total == 0) {
            val extra = if (overdue.isNotEmpty()) "\nLekin ${overdue.size} purane overdue tasks baki hain." else ""
            return "$selectedDate ke liye abhi koi task nahi hai.$extra\nTum mujhse study guide, auto-categorize, completion history, ya task plan ke baare mein pooch sakti ho."
        }

        val percent = (completed.size * 100) / total
        val byCat = dayTasks.groupBy { it.category }
            .entries
            .joinToString(", ") { "${it.key}:${it.value.size}" }
        val nextUp = pending.firstOrNull()?.let { "\nAgla step: ${it.title}" } ?: "\nSab tasks complete!"

        return "Overview ($selectedDate):\n• Done: ${completed.size}/$total ($percent%)\n• Pending: ${pending.size}\n• Categories: $byCat$nextUp"
    }

    private suspend fun tryCloudAssistant(
        question: String,
        selectedDate: String,
        dayTasks: List<Task>,
        allTasks: List<Task>,
        chatHistory: List<Pair<String, String>>
    ): String? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val daySummary = dayTasks.joinToString("\n") {
                "- [${if (it.isCompleted) "DONE" else "TODO"}] ${it.title} (cat=${it.category}, time=${it.time ?: "none"}, dur=${it.duration ?: "none"}, focus=${it.isTopFocus}, completedAt=${it.completedAt ?: "none"})"
            }
            val completedHistorySummary = allTasks.filter { it.isCompleted }
                .takeLast(15)
                .joinToString("\n") { "- ${it.title} (cat=${it.category}, date=${it.date}, completedAt=${it.completedAt ?: "unknown"})" }
            val recentChat = chatHistory.takeLast(8).joinToString("\n") { (role, msg) -> "$role:$msg" }

            val url = URL(CLOUD_ENDPOINT_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $API_KEY")
            }

            val payload = JSONObject().apply {
                put("mode", "task_companion")
                put("selectedDate", selectedDate)
                put("question", question)
                put("dayTasks", daySummary)
                put("completedHistory", completedHistorySummary)
                put("chatHistory", recentChat)
            }.toString()

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val code = connection.responseCode
            if (code !in 200..299) return@withContext null

            val responseBody = BufferedReader(
                InputStreamReader(connection.inputStream, Charsets.UTF_8)
            ).use { it.readText() }

            val json = JSONObject(responseBody)
            json.optString("reply", "").trim().takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private suspend fun tryCloudSplit(text: String): Result<List<String>> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(CLOUD_ENDPOINT_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $API_KEY")
            }

            val payload = JSONObject().apply {
                put("mode", "smart_split")
                put("text", text)
            }.toString()

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(RuntimeException("HTTP $code"))
            }

            val responseBody = BufferedReader(
                InputStreamReader(connection.inputStream, Charsets.UTF_8)
            ).use { it.readText() }

            val json = JSONObject(responseBody)
            val tasksArray: JSONArray? = json.optJSONArray("tasks")
            if (tasksArray != null && tasksArray.length() > 0) {
                val list = mutableListOf<String>()
                for (i in 0 until tasksArray.length()) {
                    val item = tasksArray.optString(i, "").trim()
                    if (item.isNotEmpty()) list.add(item)
                }
                if (list.isNotEmpty()) return@withContext Result.success(list.distinct())
            }

            Result.failure(RuntimeException("Empty tasks in response"))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }
}
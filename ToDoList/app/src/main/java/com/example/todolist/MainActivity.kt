package com.example.todolist

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private enum class SortOrder {
        DEFAULT,
        TOP_FOCUS_FIRST,
        PENDING_FIRST,
        TIME_ASC
    }

    private enum class AppThemeMode(
        val label: String,
        val keyName: String,
        val isDark: Boolean,
        val bgRes: Int,
        val surfaceRes: Int,
        val elevatedRes: Int,
        val textRes: Int,
        val mutedRes: Int,
        val accentRes: Int,
        val secondaryAccentRes: Int
    ) {
        WARM_CREAM(
            label = "Warm Cream (Default)",
            keyName = "warm_cream",
            isDark = false,
            bgRes = R.color.themeSandstoneBg,
            surfaceRes = R.color.themeSandstoneSurface,
            elevatedRes = R.color.themeSandstoneSurface,
            textRes = R.color.themeSandstoneText,
            mutedRes = R.color.themeSandstoneMuted,
            accentRes = R.color.themeSandstoneAccent,
            secondaryAccentRes = R.color.themeSandstoneAccent
        ),
        MINT_CALM(
            label = "Mint Calm",
            keyName = "mint_calm",
            isDark = false,
            bgRes = R.color.themeMintBg,
            surfaceRes = R.color.themeMintSurface,
            elevatedRes = R.color.themeMintSurface,
            textRes = R.color.themeMintText,
            mutedRes = R.color.themeMintMuted,
            accentRes = R.color.themeMintAccent,
            secondaryAccentRes = R.color.themeMintAccent
        ),
        LAVENDER_STUDY(
            label = "Lavender Study",
            keyName = "lavender_study",
            isDark = false,
            bgRes = R.color.themeLavenderBg,
            surfaceRes = R.color.themeLavenderSurface,
            elevatedRes = R.color.themeLavenderSurface,
            textRes = R.color.themeLavenderText,
            mutedRes = R.color.themeLavenderMuted,
            accentRes = R.color.themeLavenderAccent,
            secondaryAccentRes = R.color.themeLavenderAccent
        ),
        MIDNIGHT_INDIGO(
            label = "Midnight Indigo (Dark)",
            keyName = "midnight_indigo",
            isDark = true,
            bgRes = R.color.themeMidnightBg,
            surfaceRes = R.color.themeMidnightSurface,
            elevatedRes = R.color.themeMidnightCardElevated,
            textRes = R.color.themeMidnightText,
            mutedRes = R.color.themeMidnightMuted,
            accentRes = R.color.themeMidnightAccent,
            secondaryAccentRes = R.color.themeMidnightSecondaryAccent
        ),
        VELVET_PLUM(
            label = "Velvet Plum (Dark)",
            keyName = "velvet_plum",
            isDark = true,
            bgRes = R.color.themePlumBg,
            surfaceRes = R.color.themePlumSurface,
            elevatedRes = R.color.themePlumCardElevated,
            textRes = R.color.themePlumText,
            mutedRes = R.color.themePlumMuted,
            accentRes = R.color.themePlumAccent,
            secondaryAccentRes = R.color.themePlumSecondaryAccent
        )
    }

    private var cameraImageUri: Uri? = null
    private var attachedImagePath: String? = null
    private var onAssistantSpokenCallback: ((String) -> Unit)? = null

    private val galleryOcrLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { extractTextFromImage(it) }
    }

    private val cameraOcrLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        if (success) {
            cameraImageUri?.let { extractTextFromImage(it) }
        }
    }

    private val tasks = mutableListOf<Task>()
    private val allTasks = mutableListOf<Task>()
    private var selectedDate: String = Task.getTodayDate()
    private var selectedCategory: String = "All"
    private var selectedStatusFilter: String = "All"
    private var currentSortOrder: SortOrder = SortOrder.DEFAULT
    private var currentThemeMode: AppThemeMode = AppThemeMode.WARM_CREAM
    private lateinit var emptyFooterView: View
    private lateinit var dashboardHeaderView: View

    private lateinit var arrayAdapter: TimelineTaskAdapter
    private val selectedTaskIds = mutableSetOf<Int>()
    private var isSelectionMode = false

    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spokenText = matches?.firstOrNull()?.trim()
            if (!spokenText.isNullOrEmpty()) {
                val etInput = findViewById<EditText>(R.id.etTaskInput)
                etInput.setText(spokenText)
                etInput.setSelection(spokenText.length)
            }
        }
    }

    private val assistantVoiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spokenText = matches?.firstOrNull()?.trim()
            if (!spokenText.isNullOrEmpty()) {
                onAssistantSpokenCallback?.invoke(spokenText)
            }
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private var pendingImportedTasks: List<Task> = emptyList()

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        BackupManager.parseTasksFromUri(this, uri)
            .onSuccess { importedList ->
                pendingImportedTasks = importedList
                showRestoreModeDialog(importedList)
            }
            .onFailure {
                Toast.makeText(this, "Invalid or unreadable backup JSON", Toast.LENGTH_SHORT).show()
            }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applySavedLanguage()

        currentThemeMode = loadSavedThemeMode()
        val desiredNightMode = if (currentThemeMode.isDark) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        if (AppCompatDelegate.getDefaultNightMode() != desiredNightMode) {
            AppCompatDelegate.setDefaultNightMode(desiredNightMode)
        }

        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        ReminderScheduler.ensureNotificationChannel(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val listview = findViewById<ListView>(R.id.listView)
        val button = findViewById<Button>(R.id.btnAddTask)
        val btnDeleteSelected = findViewById<ImageButton>(R.id.btnDeleteSelected)
        val btnSelectAll = findViewById<ImageButton>(R.id.btnSelectAll)
        val btnScanOcr = findViewById<ImageButton>(R.id.btnScanOcr)

        btnScanOcr.setOnClickListener {
            showPhotoOptionsDialog()
        }

        loadTasks()
        setupCalendarAndDateStrip()

        dashboardHeaderView = layoutInflater.inflate(R.layout.header_dashboard, listview, false)
        emptyFooterView = layoutInflater.inflate(R.layout.footer_empty_tasks, listview, false)
        listview.addHeaderView(dashboardHeaderView, null, false)
        listview.addFooterView(emptyFooterView, null, false)

        setupDashboardControls()
        refreshFilteredTasks()

        arrayAdapter = TimelineTaskAdapter(
            context = this,
            tasks = tasks,
            selectedIds = selectedTaskIds,
            onToggleComplete = { task ->
                task.isCompleted = !task.isCompleted
                if (task.isCompleted) {
                    task.completedAt = AiTaskHelper.nowTimestampString()
                    ReminderScheduler.cancelForTask(this, task.id)
                    ReminderScheduler.stopActiveBell()
                } else {
                    task.completedAt = null
                    ReminderScheduler.scheduleForTask(this, task)
                }
                saveTasks()
                renderDateStrip()
                refreshFilteredTasks()
            },
            onCardClick = { task ->
                if (isSelectionMode) {
                    toggleTaskSelection(task)
                } else {
                    showEditTaskDialog(task)
                }
            },
            onCardLongClick = { task ->
                isSelectionMode = true
                toggleTaskSelection(task)
            }
        )
        listview.adapter = arrayAdapter

        btnDeleteSelected.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.dialog_delete_selected_title))
                .setMessage(getString(R.string.dialog_delete_selected_msg, selectedTaskIds.size))
                .setPositiveButton(getString(R.string.btn_yes)) { _, _ ->
                    val toDelete = allTasks.filter { selectedTaskIds.contains(it.id) }
                    allTasks.removeAll(toDelete)
                    for (deletedTask in toDelete) {
                        ReminderScheduler.cancelForTask(this, deletedTask.id)
                    }
                    exitSelectionMode()
                    saveTasks()
                    renderDateStrip()
                    refreshFilteredTasks()
                }
                .setNegativeButton(getString(R.string.btn_no), null)
                .show()
        }

        button.setOnClickListener {
            addNewTask()
        }

        btnSelectAll.setOnClickListener {
            if (tasks.isEmpty()) return@setOnClickListener
            if (selectedTaskIds.size == tasks.size) {
                exitSelectionMode()
            } else {
                selectedTaskIds.clear()
                selectedTaskIds.addAll(tasks.map { it.id })
                updateSelectionHeaderUI()
                arrayAdapter.notifyDataSetChanged()
            }
        }

        findViewById<ImageButton>(R.id.btnVoiceMic).setOnClickListener {
            val langExtra = if (loadSavedLanguageTag() == "hi") "hi-IN" else "en-IN"
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langExtra)
                putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.assistant_voice_prompt))
            }
            if (intent.resolveActivity(packageManager) != null) {
                voiceLauncher.launch(intent)
            } else {
                Toast.makeText(this, "Voice typing not available on this device", Toast.LENGTH_SHORT).show()
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isSelectionMode) {
                    exitSelectionMode()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        findViewById<ImageButton>(R.id.btnMoreMenu).setOnClickListener {
            Log.d("MainActivity", "3-dot btnMoreMenu clicked")
            SettingsBottomSheetFragment().show(supportFragmentManager, "SettingsBottomSheet")
        }

        applyThemeVisuals()
    }

    private fun loadSavedLanguageTag(): String {
        val prefs = getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        return prefs.getString("selected_app_language", "en") ?: "en"
    }

    private fun saveLanguageTag(langTag: String) {
        val prefs = getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        prefs.edit().putString("selected_app_language", langTag).apply()
    }

    private fun applySavedLanguage() {
        val langTag = loadSavedLanguageTag()
        val currentLocales = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (currentLocales != langTag) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(langTag))
        }
    }

    internal fun showLanguagePickerDialog() {
        val labels = arrayOf(getString(R.string.lang_english), getString(R.string.lang_hindi))
        val tags = arrayOf("en", "hi")
        val currentTag = loadSavedLanguageTag()
        val checkedIndex = tags.indexOf(currentTag).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.language_dialog_title))
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                val chosenTag = tags[which]
                saveLanguageTag(chosenTag)
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(chosenTag))
                dialog.dismiss()
                recreate()
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun loadSavedThemeMode(): AppThemeMode {
        val prefs = getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        val savedKey = prefs.getString("selected_app_theme", AppThemeMode.WARM_CREAM.keyName)
        return AppThemeMode.entries.firstOrNull { it.keyName == savedKey } ?: AppThemeMode.WARM_CREAM
    }

    private fun saveThemeMode(mode: AppThemeMode) {
        val prefs = getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        prefs.edit().putString("selected_app_theme", mode.keyName).apply()
    }

    private fun themeBgColor(): Int = ContextCompat.getColor(this, currentThemeMode.bgRes)

    private fun themeSurfaceColor(): Int = ContextCompat.getColor(this, currentThemeMode.surfaceRes)

    private fun themeElevatedColor(): Int = ContextCompat.getColor(this, currentThemeMode.elevatedRes)

    private fun themeTextColor(): Int = ContextCompat.getColor(this, currentThemeMode.textRes)

    private fun themeMutedColor(): Int = ContextCompat.getColor(this, currentThemeMode.mutedRes)

    private fun themeAccentColor(): Int = ContextCompat.getColor(this, currentThemeMode.accentRes)

    private fun themeSecondaryAccentColor(): Int =
        ContextCompat.getColor(this, currentThemeMode.secondaryAccentRes)

    private fun applyThemeVisuals() {
        val bgColor = themeBgColor()
        val surfaceColor = themeSurfaceColor()
        val elevatedColor = themeElevatedColor()
        val textColor = themeTextColor()
        val mutedColor = themeMutedColor()
        val accentColor = themeAccentColor()
        val secondaryColor = themeSecondaryAccentColor()

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = !currentThemeMode.isDark
        insetsController.isAppearanceLightNavigationBars = !currentThemeMode.isDark

        val rootView = findViewById<View>(R.id.main)
        val bottomBar = findViewById<View>(R.id.bottomCapsuleBar)
        val btnAdd = findViewById<View>(R.id.btnAddTask)
        val listView = findViewById<ListView>(R.id.listView)
        val etTaskInput = findViewById<EditText>(R.id.etTaskInput)

        rootView?.setBackgroundColor(bgColor)
        listView?.setBackgroundColor(bgColor)
        bottomBar?.backgroundTintList = ColorStateList.valueOf(surfaceColor)
        btnAdd?.backgroundTintList = ColorStateList.valueOf(accentColor)

        etTaskInput?.setTextColor(textColor)
        etTaskInput?.setHintTextColor(mutedColor)

        val iconIds = listOf(
            R.id.btnCalendar,
            R.id.btnMoreMenu,
            R.id.btnVoiceMic,
            R.id.btnScanOcr,
            R.id.btnDeleteSelected,
            R.id.btnSelectAll
        )
        for (id in iconIds) {
            findViewById<ImageButton>(id)?.imageTintList = ColorStateList.valueOf(textColor)
        }

        if (::dashboardHeaderView.isInitialized) {
            dashboardHeaderView.findViewById<View>(R.id.progressCardContainer)
                ?.backgroundTintList = ColorStateList.valueOf(surfaceColor)
            dashboardHeaderView.findViewById<ProgressBar>(R.id.progressRing)
                ?.progressTintList = ColorStateList.valueOf(accentColor)
            dashboardHeaderView.findViewById<TextView>(R.id.tvProgressPercent)
                ?.setTextColor(textColor)
            dashboardHeaderView.findViewById<TextView>(R.id.tvProgressCount)
                ?.setTextColor(mutedColor)
            dashboardHeaderView.findViewById<TextView>(R.id.tvRemainingCount)
                ?.setTextColor(accentColor)
            dashboardHeaderView.findViewById<TextView>(R.id.tvStreakBadge)
                ?.setTextColor(secondaryColor)
            dashboardHeaderView.findViewById<TextView>(R.id.tvResetCategory)
                ?.setTextColor(accentColor)
            dashboardHeaderView.findViewById<TextView>(R.id.tvTasksSectionHeader)
                ?.setTextColor(textColor)

            listOf(
                R.id.cardCatWork,
                R.id.cardCatPersonal,
                R.id.cardCatGroceries,
                R.id.cardCatStudy
            ).forEach { cardId ->
                dashboardHeaderView.findViewById<View>(cardId)
                    ?.backgroundTintList = ColorStateList.valueOf(elevatedColor)
            }

            listOf(
                R.id.tvWorkCount,
                R.id.tvPersonalCount,
                R.id.tvGroceriesCount,
                R.id.tvStudyCount
            ).forEach { countId ->
                dashboardHeaderView.findViewById<TextView>(countId)
                    ?.setTextColor(mutedColor)
            }
        }
    }

    internal fun showThemePickerDialog() {
        val labels = AppThemeMode.entries.map { it.label }.toTypedArray()
        val checkedIndex = AppThemeMode.entries.indexOf(currentThemeMode).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.theme_dialog_title))
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                val chosen = AppThemeMode.entries[which]
                val needRecreate = chosen.isDark != currentThemeMode.isDark
                currentThemeMode = chosen
                saveThemeMode(chosen)
                dialog.dismiss()
                if (needRecreate) {
                    AppCompatDelegate.setDefaultNightMode(
                        if (chosen.isDark) {
                            AppCompatDelegate.MODE_NIGHT_YES
                        } else {
                            AppCompatDelegate.MODE_NIGHT_NO
                        }
                    )
                    recreate()
                } else {
                    applyThemeVisuals()
                    renderDateStrip()
                    refreshFilteredTasks()
                    Toast.makeText(this, "Theme: ${chosen.label}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun showPhotoOptionsDialog() {
        val options = arrayOf(
            getString(R.string.scan_camera),
            getString(R.string.scan_gallery)
        )

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.choose_option))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openCameraForOcr()
                    1 -> galleryOcrLauncher.launch("image/*")
                }
            }
            .show()
    }

    private fun openCameraForOcr() {
        val tempFile = File(cacheDir, "ocr_temp_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", tempFile)
        cameraImageUri = uri
        cameraOcrLauncher.launch(uri)
    }

    private fun saveImageToInternalStorage(uri: Uri): String? {
        return try {
            val inputStream = contentResolver.openInputStream(uri)
            val bitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            val file = File(filesDir, "task_img_${System.currentTimeMillis()}.jpg")
            val outputStream = FileOutputStream(file)
            bitmap.compress(Bitmap.CompressFormat.JPEG, 75, outputStream)
            outputStream.flush()
            outputStream.close()
            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun extractTextFromImage(imageUri: Uri) {
        val recognizer = TextRecognition.getClient(
            DevanagariTextRecognizerOptions.Builder().build()
        )
        try {
            val image = InputImage.fromFilePath(this, imageUri)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val rawText = visionText.text
                    if (rawText.isBlank()) {
                        Toast.makeText(this, getString(R.string.no_text_found), Toast.LENGTH_SHORT).show()
                        return@addOnSuccessListener
                    }

                    val cleanedTasks = rawText.lines()
                        .map { line ->
                            line.replace(Regex("^\\s*(?:\\d+[.)\\-,:]|[-*•])\\s*"), "").trim()
                        }
                        .filter { line ->
                            line.count { it.isLetterOrDigit() } >= 2
                        }

                    val etTaskInput = findViewById<EditText>(R.id.etTaskInput)

                    if (cleanedTasks.size <= 1) {
                        etTaskInput.setText(cleanedTasks.firstOrNull() ?: rawText.trim())
                    } else {
                        val previewList = cleanedTasks.joinToString("\n") { "• $it" }

                        AlertDialog.Builder(this)
                            .setTitle(getString(R.string.items_found, cleanedTasks.size))
                            .setMessage(previewList)
                            .setPositiveButton(getString(R.string.add_all_separately)) { _, _ ->
                                for (taskText in cleanedTasks) {
                                    etTaskInput.setText(taskText)
                                    addNewTask()
                                }
                            }
                            .setNegativeButton(getString(R.string.keep_in_one_box)) { _, _ ->
                                etTaskInput.setText(rawText)
                            }
                            .show()
                    }
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun addNewTask() {
        val taskInput = findViewById<EditText>(R.id.etTaskInput)
        val taskName = taskInput.text.toString().trim()
        if (taskName.isNotEmpty()) {
            val activeCat = if (selectedCategory == "All") "Personal" else selectedCategory
            val task = Task(title = taskName, category = activeCat, date = selectedDate)
            allTasks.add(task)
            saveTasks()
            renderDateStrip()
            refreshFilteredTasks()
            taskInput.text.clear()
        } else {
            val toast = Toast.makeText(this, "Please enter a valid task!", Toast.LENGTH_LONG)
            toast.show()
        }
    }

    private fun saveTasks() {
        val sharedPreferences = getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        val jsonArray = JSONArray()
        for (task in allTasks) {
            jsonArray.put(task.toJson())
        }
        sharedPreferences.edit().putString("tasks_list", jsonArray.toString()).apply()
    }

    private fun loadTasks() {
        val sharedPreferences = getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        val savedJson = sharedPreferences.getString("tasks_list", null)
        if (savedJson != null) {
            allTasks.clear()
            val jsonArray = JSONArray(savedJson)
            for (i in 0 until jsonArray.length()) {
                val jsonObject = jsonArray.getJSONObject(i)
                allTasks.add(Task.fromJson(jsonObject))
            }
        }
    }

    private fun setupCalendarAndDateStrip() {
        val btnCalendar = findViewById<ImageButton>(R.id.btnCalendar)
        btnCalendar.setOnClickListener {
            val cal = Calendar.getInstance()
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            sdf.parse(selectedDate)?.let { cal.time = it }

            DatePickerDialog(
                this,
                { _, year, month, dayOfMonth ->
                    cal.set(year, month, dayOfMonth)
                    selectedDate = sdf.format(cal.time)
                    renderDateStrip()
                    refreshFilteredTasks()
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }
        renderDateStrip()
    }

    private fun renderDateStrip() {
        val container = findViewById<LinearLayout>(R.id.dateStripContainer)
        container.removeAllViews()

        val dbFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayNameFormat = SimpleDateFormat("EEE", Locale.US)
        val dayNumFormat = SimpleDateFormat("dd", Locale.US)

        val cal = Calendar.getInstance()
        dbFormat.parse(selectedDate)?.let { cal.time = it }
        cal.add(Calendar.DAY_OF_MONTH, -2)

        val accentColor = themeAccentColor()
        val surfaceColor = themeSurfaceColor()
        val textColor = themeTextColor()
        val mutedColor = themeMutedColor()

        for (i in 0 until 7) {
            val pillDateStr = dbFormat.format(cal.time)
            val pillView = layoutInflater.inflate(R.layout.item_date_pill, container, false)

            val root = pillView.findViewById<LinearLayout>(R.id.datePillRoot)
            val tvDayName = pillView.findViewById<TextView>(R.id.tvDayName)
            val tvDayNum = pillView.findViewById<TextView>(R.id.tvDayNumber)
            val viewDot = pillView.findViewById<View>(R.id.viewDateDot)

            tvDayName.text = dayNameFormat.format(cal.time)
            tvDayNum.text = dayNumFormat.format(cal.time)

            val isSelected = (pillDateStr == selectedDate)
            val hasTasks = allTasks.any { it.date == pillDateStr }

            if (isSelected) {
                root.backgroundTintList = ColorStateList.valueOf(accentColor)
                tvDayName.setTextColor(Color.WHITE)
                tvDayNum.setTextColor(Color.WHITE)
                viewDot.backgroundTintList = ColorStateList.valueOf(Color.WHITE)
            } else {
                root.backgroundTintList = if (currentThemeMode.isDark) {
                    ColorStateList.valueOf(surfaceColor)
                } else {
                    null
                }
                tvDayName.setTextColor(mutedColor)
                tvDayNum.setTextColor(textColor)
                viewDot.backgroundTintList = ColorStateList.valueOf(mutedColor)
            }

            viewDot.visibility = if (hasTasks) View.VISIBLE else View.INVISIBLE

            pillView.setOnClickListener {
                selectedDate = pillDateStr
                renderDateStrip()
                refreshFilteredTasks()
            }

            container.addView(pillView)
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
    }

    private fun setupDashboardControls() {
        val chipAll = dashboardHeaderView.findViewById<TextView>(R.id.chipFilterAll)
        val chipPending = dashboardHeaderView.findViewById<TextView>(R.id.chipFilterPending)
        val chipCompleted = dashboardHeaderView.findViewById<TextView>(R.id.chipFilterCompleted)

        chipAll.setOnClickListener { selectedStatusFilter = "All"; refreshFilteredTasks() }
        chipPending.setOnClickListener { selectedStatusFilter = "Pending"; refreshFilteredTasks() }
        chipCompleted.setOnClickListener { selectedStatusFilter = "Completed"; refreshFilteredTasks() }

        val toggleCategory = { cat: String ->
            selectedCategory = if (selectedCategory == cat) "All" else cat
            refreshFilteredTasks()
        }

        dashboardHeaderView.findViewById<View>(R.id.cardCatWork).setOnClickListener { toggleCategory("Work") }
        dashboardHeaderView.findViewById<View>(R.id.cardCatPersonal).setOnClickListener { toggleCategory("Personal") }
        dashboardHeaderView.findViewById<View>(R.id.cardCatGroceries).setOnClickListener { toggleCategory("Groceries") }
        dashboardHeaderView.findViewById<View>(R.id.cardCatStudy).setOnClickListener { toggleCategory("Study") }
        dashboardHeaderView.findViewById<View>(R.id.tvResetCategory).setOnClickListener {
            selectedCategory = "All"
            refreshFilteredTasks()
        }
    }

    private fun refreshFilteredTasks() {
        val dateTasks = allTasks.filter { it.date == selectedDate }
        val filtered = dateTasks.filter { task ->
            val matchCat = (selectedCategory == "All" || task.category == selectedCategory)
            val matchStatus = when (selectedStatusFilter) {
                "Pending" -> !task.isCompleted
                "Completed" -> task.isCompleted
                else -> true
            }
            matchCat && matchStatus
        }

        val sorted = when (currentSortOrder) {
            SortOrder.DEFAULT -> filtered
            SortOrder.TOP_FOCUS_FIRST -> filtered.sortedByDescending { it.isTopFocus }
            SortOrder.PENDING_FIRST -> filtered.sortedBy { it.isCompleted }
            SortOrder.TIME_ASC -> filtered.sortedWith(
                compareBy<Task> { it.time.isNullOrBlank() }
                    .thenBy { parseSortTimeMinutes(it.time) }
            )
        }

        tasks.clear()
        tasks.addAll(sorted)

        if (::arrayAdapter.isInitialized) {
            arrayAdapter.notifyDataSetChanged()
        }
        updateSelectionHeaderUI()

        if (::emptyFooterView.isInitialized) {
            val emptyBox = emptyFooterView.findViewById<View>(R.id.emptyStateContainer)
            emptyBox.visibility = if (tasks.isEmpty()) View.VISIBLE else View.GONE
        }

        updateDashboardUI()
    }

    private fun updateDashboardUI() {
        if (!::dashboardHeaderView.isInitialized) return

        val dateTasks = allTasks.filter { it.date == selectedDate }
        val total = dateTasks.size
        val done = dateTasks.count { it.isCompleted }
        val remaining = total - done
        val percent = if (total > 0) (done * 100) / total else 0

        dashboardHeaderView.findViewById<ProgressBar>(R.id.progressRing).progress = percent
        dashboardHeaderView.findViewById<TextView>(R.id.tvProgressPercent).text = "$percent%"
        dashboardHeaderView.findViewById<TextView>(R.id.tvProgressCount).text = "$done of $total tasks done"
        dashboardHeaderView.findViewById<TextView>(R.id.tvRemainingCount).text = "$remaining remaining"
        dashboardHeaderView.findViewById<TextView>(R.id.tvStreakBadge).text =
            "🔥 ${calculateStreak(done > 0 && selectedDate == Task.getTodayDate())}d"

        val pills = listOf(
            "All" to dashboardHeaderView.findViewById<TextView>(R.id.chipFilterAll),
            "Pending" to dashboardHeaderView.findViewById<TextView>(R.id.chipFilterPending),
            "Completed" to dashboardHeaderView.findViewById<TextView>(R.id.chipFilterCompleted)
        )
        val activeColor = themeAccentColor()
        val inactiveSurface = themeElevatedColor()
        val textColor = themeTextColor()

        for ((name, tv) in pills) {
            if (selectedStatusFilter == name) {
                tv.backgroundTintList = ColorStateList.valueOf(activeColor)
                tv.setTextColor(Color.WHITE)
            } else {
                tv.backgroundTintList = ColorStateList.valueOf(inactiveSurface)
                tv.setTextColor(textColor)
            }
        }

        val catItems = listOf(
            Triple("Work", R.id.cardCatWork, R.color.catWorkBg) to R.id.tvWorkCount,
            Triple("Personal", R.id.cardCatPersonal, R.color.catPersonalBg) to R.id.tvPersonalCount,
            Triple("Groceries", R.id.cardCatGroceries, R.color.catGroceriesBg) to R.id.tvGroceriesCount,
            Triple("Study", R.id.cardCatStudy, R.color.catStudyBg) to R.id.tvStudyCount
        )
        for ((cardInfo, countId) in catItems) {
            val (catName, cardId, bgColorRes) = cardInfo
            val card = dashboardHeaderView.findViewById<View>(cardId)
            val countTv = dashboardHeaderView.findViewById<TextView>(countId)

            val count = dateTasks.count { it.category == catName }
            countTv.text = if (count == 1) "1 task" else "$count tasks"
            countTv.setTextColor(themeMutedColor())

            val bg = card.background.mutate() as GradientDrawable
            val cardFill = if (currentThemeMode.isDark) {
                themeElevatedColor()
            } else {
                ContextCompat.getColor(this, bgColorRes)
            }
            bg.setColor(cardFill)
            if (selectedCategory == catName) {
                bg.setStroke(4, activeColor)
            } else {
                bg.setStroke(2, ContextCompat.getColor(this, R.color.cardStroke))
            }
        }

        dashboardHeaderView.findViewById<TextView>(R.id.tvTasksSectionHeader).text =
            if (selectedCategory == "All") "Tasks" else "$selectedCategory Tasks"
    }

    private fun calculateStreak(completedToday: Boolean): Int {
        val prefs = getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        val today = Task.getTodayDate()
        var streak = prefs.getInt("streak_count", 0)
        val lastDate = prefs.getString("last_streak_date", null)

        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_MONTH, -1)
        val yesterday = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

        if (completedToday && lastDate != today) {
            streak = if (lastDate == yesterday) streak + 1 else 1
            prefs.edit().putInt("streak_count", streak).putString("last_streak_date", today).apply()
        } else if (lastDate != today && lastDate != yesterday) {
            streak = 0
        }
        return streak
    }

    private fun toggleTaskSelection(task: Task) {
        if (selectedTaskIds.contains(task.id)) {
            selectedTaskIds.remove(task.id)
        } else {
            selectedTaskIds.add(task.id)
        }
        if (selectedTaskIds.isEmpty()) {
            exitSelectionMode()
        } else {
            updateSelectionHeaderUI()
            arrayAdapter.notifyDataSetChanged()
        }
    }

    private fun exitSelectionMode() {
        isSelectionMode = false
        selectedTaskIds.clear()
        updateSelectionHeaderUI()
        if (::arrayAdapter.isInitialized) arrayAdapter.notifyDataSetChanged()
    }

    private fun updateSelectionHeaderUI() {
        val btnDeleteSelected = findViewById<ImageButton>(R.id.btnDeleteSelected)
        val btnSelectAll = findViewById<ImageButton>(R.id.btnSelectAll)
        val btnMoreMenu = findViewById<ImageButton>(R.id.btnMoreMenu)

        btnDeleteSelected.visibility = if (isSelectionMode) View.VISIBLE else View.GONE
        btnSelectAll.visibility = if (isSelectionMode) View.VISIBLE else View.GONE
        btnMoreMenu.visibility = if (isSelectionMode) View.GONE else View.VISIBLE
    }

    private fun showEditTaskDialog(task: Task) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_edit_task, null)
        val etTitle = dialogView.findViewById<EditText>(R.id.etEditTitle)
        val btnTime = dialogView.findViewById<AppCompatButton>(R.id.btnEditTime)
        val btnClearTime = dialogView.findViewById<ImageButton>(R.id.btnClearTime)
        val etDuration = dialogView.findViewById<EditText>(R.id.etEditDuration)
        val cbTopFocus = dialogView.findViewById<CheckBox>(R.id.cbEditTopFocus)

        etTitle.setText(task.title)
        etDuration.setText(task.duration ?: "")
        cbTopFocus.isChecked = task.isTopFocus

        var chosenCategory = task.category
        var chosenDate: String = task.date
        var chosenTime: String? = task.time
        var chosenTriggerMillis: Long? = null

        val dateSdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val timeSdf = SimpleDateFormat("hh:mm a", Locale.US)

        btnTime.text = if (chosenTime.isNullOrBlank()) "Set Time" else "$chosenDate • $chosenTime"

        val catChips = listOf(
            "Work" to dialogView.findViewById<TextView>(R.id.chipEditWork),
            "Personal" to dialogView.findViewById<TextView>(R.id.chipEditPersonal),
            "Groceries" to dialogView.findViewById<TextView>(R.id.chipEditGroceries),
            "Study" to dialogView.findViewById<TextView>(R.id.chipEditStudy)
        )

        val refreshChips = {
            val activeCol = themeAccentColor()
            val inactiveCol = themeElevatedColor()
            val textCol = themeTextColor()
            for ((name, tv) in catChips) {
                if (chosenCategory == name) {
                    tv.backgroundTintList = ColorStateList.valueOf(activeCol)
                    tv.setTextColor(Color.WHITE)
                } else {
                    tv.backgroundTintList = ColorStateList.valueOf(inactiveCol)
                    tv.setTextColor(textCol)
                }
            }
        }
        refreshChips()
        for ((name, tv) in catChips) {
            tv.setOnClickListener { chosenCategory = name; refreshChips() }
        }

        if (dialogView is LinearLayout) {
            val pad = (8 * resources.displayMetrics.density).toInt()
            val tvQuickLabel = TextView(this).apply {
                text = "Quick Reminder Timer (1h – 1y):"
                textSize = 12f
                setTextColor(themeMutedColor())
                setPadding(0, pad, 0, 4)
            }

            val presetScroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
            }
            val presetRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            val applyPreset: (String, Int, Int, Int) -> Unit = { label, field, amount, durationSec ->
                val cal = Calendar.getInstance()
                cal.add(field, amount)
                chosenDate = dateSdf.format(cal.time)
                chosenTime = timeSdf.format(cal.time)
                chosenTriggerMillis = cal.timeInMillis
                btnTime.text = "$chosenDate • $chosenTime"
                ReminderScheduler.saveDurationMs(this, durationSec * 1000L)
                Toast.makeText(
                    this,
                    "Reminder set: $label (${durationSec}s bell)",
                    Toast.LENGTH_SHORT
                ).show()
            }

            val presets = listOf(
                Triple("+1h", Calendar.HOUR_OF_DAY, 1) to 4,
                Triple("+1d", Calendar.DAY_OF_MONTH, 1) to 4,
                Triple("+2d", Calendar.DAY_OF_MONTH, 2) to 4,
                Triple("+1m", Calendar.MONTH, 1) to 4,
                Triple("+1y", Calendar.YEAR, 1) to 4
            )

            for ((info, bellSec) in presets) {
                val (label, field, amount) = info
                val btnPreset = Button(this).apply {
                    text = label
                    isAllCaps = false
                    setOnClickListener { applyPreset(label, field, amount, bellSec) }
                }
                presetRow.addView(btnPreset)
            }
            presetScroll.addView(presetRow)

            var currentVol = ReminderScheduler.getSavedVolumePercent(this)
            val tvVolLabel = TextView(this).apply {
                text = "Bell Volume: $currentVol% (3.5s auto-stop)"
                textSize = 12f
                setTextColor(themeMutedColor())
                setPadding(0, pad, 0, 2)
            }

            val seekVolume = SeekBar(this).apply {
                max = 100
                progress = currentVol
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        currentVol = progress
                        ReminderScheduler.saveVolumePercent(this@MainActivity, progress)
                        tvVolLabel.text = "Bell Volume: $progress% (3.5s auto-stop)"
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
            }

            val btnTestBellNow = Button(this).apply {
                text = "Test Bell & Notification (3.5s)"
                isAllCaps = false
                setOnClickListener {
                    val previewTitle = etTitle.text.toString().trim().ifEmpty { task.title }
                    ReminderScheduler.triggerBellAndNotification(
                        context = this@MainActivity,
                        taskId = task.id,
                        taskTitle = previewTitle,
                        category = chosenCategory,
                        dueDate = chosenDate
                    )
                }
            }

            dialogView.addView(tvQuickLabel)
            dialogView.addView(presetScroll)
            dialogView.addView(tvVolLabel)
            dialogView.addView(seekVolume)
            dialogView.addView(btnTestBellNow)
        }

        btnTime.setOnClickListener {
            val cal = Calendar.getInstance()
            try {
                dateSdf.parse(chosenDate)?.let { d ->
                    val dCal = Calendar.getInstance().apply { time = d }
                    cal.set(Calendar.YEAR, dCal.get(Calendar.YEAR))
                    cal.set(Calendar.MONTH, dCal.get(Calendar.MONTH))
                    cal.set(Calendar.DAY_OF_MONTH, dCal.get(Calendar.DAY_OF_MONTH))
                }
            } catch (_: Exception) {
            }

            DatePickerDialog(
                this,
                { _, year, month, dayOfMonth ->
                    cal.set(Calendar.YEAR, year)
                    cal.set(Calendar.MONTH, month)
                    cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)

                    TimePickerDialog(
                        this,
                        { _, hourOfDay, minute ->
                            cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                            cal.set(Calendar.MINUTE, minute)
                            cal.set(Calendar.SECOND, 0)
                            cal.set(Calendar.MILLISECOND, 0)

                            chosenDate = dateSdf.format(cal.time)
                            chosenTime = timeSdf.format(cal.time)
                            chosenTriggerMillis = cal.timeInMillis
                            btnTime.text = "$chosenDate • $chosenTime"
                        },
                        cal.get(Calendar.HOUR_OF_DAY),
                        cal.get(Calendar.MINUTE),
                        false
                    ).show()
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        btnClearTime.setOnClickListener {
            chosenTime = null
            chosenTriggerMillis = null
            btnTime.text = "Set Time"
            ReminderScheduler.cancelForTask(this, task.id)
        }

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_edit_task_title))
            .setView(dialogView)
            .setPositiveButton(getString(R.string.btn_save)) { _, _ ->
                val newTitle = etTitle.text.toString().trim()
                if (newTitle.isNotEmpty()) {
                    task.title = newTitle
                    task.category = chosenCategory
                    task.date = chosenDate
                    task.time = chosenTime
                    task.duration = etDuration.text.toString().trim().ifEmpty { null }
                    task.isTopFocus = cbTopFocus.isChecked
                    saveTasks()

                    if (!task.isCompleted) {
                        val scheduled = if (chosenTriggerMillis != null) {
                            ReminderScheduler.scheduleAtMillis(
                                context = this,
                                taskId = task.id,
                                taskTitle = task.title,
                                category = task.category,
                                dueDate = task.date,
                                triggerAtMillis = chosenTriggerMillis!!
                            )
                        } else if (!task.time.isNullOrBlank()) {
                            ReminderScheduler.scheduleForTask(this, task)
                        } else {
                            ReminderScheduler.cancelForTask(this, task.id)
                            false
                        }
                        if (scheduled) {
                            Toast.makeText(
                                this,
                                "Reminder set: ${task.date} ${task.time.orEmpty()}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        ReminderScheduler.cancelForTask(this, task.id)
                    }

                    renderDateStrip()
                    refreshFilteredTasks()
                }
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    internal fun exportTasksBackup() {
        BackupManager.createBackupShareIntent(this, allTasks)
            .onSuccess { chooserIntent ->
                startActivity(chooserIntent)
            }
            .onFailure {
                Toast.makeText(this, "Failed to export backup", Toast.LENGTH_SHORT).show()
            }
    }

    internal fun launchImportBackupPicker() {
        importBackupLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
    }

    private fun showRestoreModeDialog(importedList: List<Task>) {
        AlertDialog.Builder(this)
            .setTitle("Restore Backup (${importedList.size} tasks)")
            .setMessage("Merge with existing tasks or replace current list?")
            .setPositiveButton("Merge") { _, _ ->
                val existingIds = allTasks.map { it.id }.toMutableSet()
                for (item in importedList) {
                    if (!existingIds.contains(item.id)) {
                        allTasks.add(item)
                        existingIds.add(item.id)
                    }
                }
                saveTasks()
                renderDateStrip()
                refreshFilteredTasks()
                Toast.makeText(this, "Backup merged", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Replace") { _, _ ->
                allTasks.clear()
                allTasks.addAll(importedList)
                saveTasks()
                renderDateStrip()
                refreshFilteredTasks()
                Toast.makeText(this, "Tasks replaced from backup", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    internal fun exportTasksBackupFromSheet() {
        exportTasksBackup()
    }

    internal fun launchImportBackupFromSheet() {
        launchImportBackupPicker()
    }

    internal fun clearCompletedTasksFromSheet() {
        val completedTasks = allTasks.filter { it.isCompleted }
        val completedCount = completedTasks.size
        if (completedCount == 0) {
            Toast.makeText(this, "No completed tasks to clear", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.sheet_clear_completed))
            .setMessage("Remove $completedCount completed task(s)?")
            .setPositiveButton("Clear") { _, _ ->
                for (completed in completedTasks) {
                    ReminderScheduler.cancelForTask(this, completed.id)
                }
                allTasks.removeAll { it.isCompleted }
                saveTasks()
                renderDateStrip()
                refreshFilteredTasks()
                Toast.makeText(this, "Completed tasks cleared", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun parseSortTimeMinutes(timeStr: String?): Int {
        if (timeStr.isNullOrBlank()) return Int.MAX_VALUE
        return try {
            val sdf = SimpleDateFormat("hh:mm a", Locale.US)
            val date = sdf.parse(timeStr.trim()) ?: return Int.MAX_VALUE
            val cal = Calendar.getInstance().apply { time = date }
            cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        } catch (_: Exception) {
            Int.MAX_VALUE
        }
    }

    internal fun showSortOptionsFromSheet() {
        val labels = arrayOf(
            "Default Order",
            "Top Focus First",
            "Pending First",
            "Time (Earliest First)"
        )
        val orders = arrayOf(
            SortOrder.DEFAULT,
            SortOrder.TOP_FOCUS_FIRST,
            SortOrder.PENDING_FIRST,
            SortOrder.TIME_ASC
        )
        val checkedIndex = orders.indexOf(currentSortOrder).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.sheet_sort_tasks))
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                currentSortOrder = orders[which]
                refreshFilteredTasks()
                Toast.makeText(this, "Sorted: ${labels[which]}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun buildShareSummaryForSelectedDate(): String {
        val dateTasks = allTasks.filter { it.date == selectedDate }
        if (dateTasks.isEmpty()) {
            return "Tasks ($selectedDate): No tasks planned."
        }

        val doneCount = dateTasks.count { it.isCompleted }
        val sb = StringBuilder()
        sb.appendLine("Tasks ($selectedDate) — $doneCount/${dateTasks.size} done")
        sb.appendLine()

        for (task in dateTasks) {
            val mark = if (task.isCompleted) "[x]" else "[ ]"
            val focusTag = if (task.isTopFocus) " ★" else ""
            val timeTag = task.time?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
            sb.appendLine("$mark ${task.title}$focusTag$timeTag — ${task.category}")
        }
        return sb.toString().trim()
    }

    internal fun shareTasksFromSheet() {
        val summary = buildShareSummaryForSelectedDate()
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Tasks ($selectedDate)")
            putExtra(Intent.EXTRA_TEXT, summary)
        }
        startActivity(Intent.createChooser(shareIntent, "Share Tasks"))
    }

    internal fun runSmartSplitFromSheet() {
        val etInput = findViewById<EditText>(R.id.etTaskInput)
        val rawText = etInput.text.toString().trim()
        if (rawText.isEmpty()) {
            Toast.makeText(this, "Type or scan a task first", Toast.LENGTH_SHORT).show()
            return
        }

        if (!AiTaskHelper.canTriggerCloud()) {
            Toast.makeText(this, "Please wait a moment before trying again", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "Processing tasks...", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            val suggestions = AiTaskHelper.smartSplitOrCleanTasks(rawText)
                .getOrElse { AiTaskHelper.offlineRuleBasedSplit(rawText) }

            val preview = suggestions.joinToString("\n") { "• $it" }

            AlertDialog.Builder(this@MainActivity)
                .setTitle("${getString(R.string.sheet_smart_split)} (${suggestions.size})")
                .setMessage(preview)
                .setPositiveButton("Add Tasks") { _, _ ->
                    val activeCat = if (selectedCategory == "All") "Personal" else selectedCategory
                    for (title in suggestions) {
                        val inferredCat = AiTaskHelper.inferCategoryFromText(title).first
                        val finalCat = if (selectedCategory == "All") inferredCat else activeCat
                        allTasks.add(Task(title = title, category = finalCat, date = selectedDate))
                    }
                    saveTasks()
                    renderDateStrip()
                    refreshFilteredTasks()
                    etInput.text.clear()
                    Toast.makeText(
                        this@MainActivity,
                        "Added ${suggestions.size} task(s)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show()
        }
    }

    private fun loadChatHistory(): MutableList<Pair<String, String>> {
        val prefs = getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("ai_assistant_chat_history", null) ?: return mutableListOf()
        val list = mutableListOf<Pair<String, String>>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val role = obj.optString("role", "user")
                val text = obj.optString("text", "")
                if (text.isNotBlank()) list.add(role to text)
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun saveChatHistory(history: List<Pair<String, String>>) {
        val prefs = getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        val arr = JSONArray()
        for ((role, text) in history) {
            val obj = JSONObject().apply {
                put("role", role)
                put("text", text)
            }
            arr.put(obj)
        }
        prefs.edit().putString("ai_assistant_chat_history", arr.toString()).apply()
    }

    private fun clearChatHistory() {
        val prefs = getSharedPreferences("ToDoPrefs", Context.MODE_PRIVATE)
        prefs.edit().remove("ai_assistant_chat_history").apply()
    }

    private fun formatChatHistoryText(history: List<Pair<String, String>>): String {
        if (history.isEmpty()) {
            return "Koi bhi sawaal ya command poochho (Hindi, English, ya Hinglish mein)—study guide, auto-categorize, completion history ('kab khatam kiya tha'), ya emotional support sab yahan milega."
        }
        return history.takeLast(12).joinToString("\n\n") { (role, text) ->
            val prefix = if (role == "user") "Tum:" else "AI Companion:"
            "$prefix\n$text"
        }
    }

    private fun showPaidQuotaDialog(onUnlocked: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.quota_dialog_title))
            .setMessage(getString(R.string.quota_dialog_msg))
            .setPositiveButton(getString(R.string.quota_unlock_test)) { _, _ ->
                AiTaskHelper.setAiUnlocked(this, true)
                Toast.makeText(this, "AI Assistant unlocked (Test)!", Toast.LENGTH_SHORT).show()
                onUnlocked()
            }
            .setNegativeButton(getString(R.string.btn_close), null)
            .show()
    }

    internal fun openAiAssistantDialog() {
        val dialog = AlertDialog.Builder(this).create()
        val chatHistory = loadChatHistory()

        val pad = (16 * resources.displayMetrics.density).toInt()
        val smallPad = (8 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val todayStr = Task.getTodayDate()
        val quotaText: () -> String = {
            if (AiTaskHelper.isAiUnlocked(this@MainActivity)) {
                getString(R.string.assistant_unlocked_plan)
            } else {
                getString(
                    R.string.assistant_free_quota,
                    AiTaskHelper.remainingFreeChatsToday(this@MainActivity, todayStr)
                )
            }
        }

        val tvQuotaInfo = TextView(this).apply {
            text = quotaText()
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.textMuted))
        }

        var voiceLangTag = if (loadSavedLanguageTag() == "hi") "hi-IN" else "en-IN"

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 4, 0, 0)
        }

        val etQuestion = EditText(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            hint = getString(R.string.assistant_hint)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.textDark))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.textMuted))
        }

        val quickRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, smallPad, 0, 0)
        }

        val quickRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 4, 0, 0)
        }

        val tvHistoryAndAnswer = TextView(this).apply {
            text = formatChatHistoryText(chatHistory)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.textDark))
            textSize = 13.5f
        }

        val scrollView = ScrollView(this).apply {
            val maxHeight = (260 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                maxHeight
            ).apply {
                topMargin = smallPad
            }
            addView(tvHistoryAndAnswer)
        }

        var pendingAddTitle: String? = null
        var pendingAddCategory: String? = null
        var pendingCompleteQuery: String? = null
        var pendingAutoCategoryApply = false

        val btnApplyAction = Button(this).apply {
            isAllCaps = false
            visibility = View.GONE
        }

        val btnClearHistory = Button(this).apply {
            text = getString(R.string.btn_clear_history)
            isAllCaps = false
            setOnClickListener {
                clearChatHistory()
                chatHistory.clear()
                tvHistoryAndAnswer.text = formatChatHistoryText(chatHistory)
                Toast.makeText(this@MainActivity, "Chat history cleared", Toast.LENGTH_SHORT).show()
            }
        }

        btnApplyAction.setOnClickListener {
            if (pendingAutoCategoryApply) {
                val suggestions = AiTaskHelper.buildAutoCategorySuggestions(allTasks)
                var updatedCount = 0
                for (sug in suggestions) {
                    val target = allTasks.find { it.id == sug.taskId }
                    if (target != null) {
                        target.category = sug.newCategory
                        updatedCount++
                    }
                }
                saveTasks()
                renderDateStrip()
                refreshFilteredTasks()
                pendingAutoCategoryApply = false
                btnApplyAction.visibility = View.GONE
                val msg = "$updatedCount tasks ki category automatic update ho gayi!"
                chatHistory.add("assistant" to msg)
                saveChatHistory(chatHistory)
                tvHistoryAndAnswer.text = formatChatHistoryText(chatHistory)
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val addTitle = pendingAddTitle
            val completeQuery = pendingCompleteQuery

            if (!addTitle.isNullOrBlank()) {
                val cat = pendingAddCategory ?: AiTaskHelper.inferCategoryFromText(addTitle).first
                allTasks.add(Task(title = addTitle, category = cat, date = selectedDate))
                saveTasks()
                renderDateStrip()
                refreshFilteredTasks()
                pendingAddTitle = null
                pendingAddCategory = null
                btnApplyAction.visibility = View.GONE
                val msg = "Task \"$addTitle\" [$cat] add ho gaya!"
                chatHistory.add("assistant" to msg)
                saveChatHistory(chatHistory)
                tvHistoryAndAnswer.text = formatChatHistoryText(chatHistory)
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
            } else if (!completeQuery.isNullOrBlank()) {
                val target = allTasks.firstOrNull {
                    !it.isCompleted && it.title.equals(completeQuery, ignoreCase = true)
                }
                if (target != null) {
                    target.isCompleted = true
                    target.completedAt = AiTaskHelper.nowTimestampString()
                    ReminderScheduler.cancelForTask(this@MainActivity, target.id)
                    saveTasks()
                    renderDateStrip()
                    refreshFilteredTasks()
                    pendingCompleteQuery = null
                    btnApplyAction.visibility = View.GONE
                    val msg = "\"${target.title}\" ko complete mark kar diya (${target.completedAt})."
                    chatHistory.add("assistant" to msg)
                    saveChatHistory(chatHistory)
                    tvHistoryAndAnswer.text = formatChatHistoryText(chatHistory)
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }

        val executePrompt: (String) -> Unit = { promptText ->
            val trimmed = promptText.trim()
            if (trimmed.isEmpty()) {
                Toast.makeText(this@MainActivity, "Pehle sawaal ya command likho", Toast.LENGTH_SHORT).show()
            } else if (!AiTaskHelper.consumeChatQuotaOrCheck(this@MainActivity, Task.getTodayDate())) {
                showPaidQuotaDialog {
                    tvQuotaInfo.text = quotaText()
                }
            } else {
                tvQuotaInfo.text = quotaText()

                etQuestion.setText("")
                pendingAddTitle = null
                pendingAddCategory = null
                pendingCompleteQuery = null
                pendingAutoCategoryApply = false
                btnApplyAction.visibility = View.GONE

                chatHistory.add("user" to trimmed)
                saveChatHistory(chatHistory)
                tvHistoryAndAnswer.text = formatChatHistoryText(chatHistory) + "\n\nAI Companion:\nSoch raha hoon..."
                scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }

                val currentDayTasks = allTasks.filter { it.date == selectedDate }
                lifecycleScope.launch {
                    val result = AiTaskHelper.askAssistant(
                        question = trimmed,
                        selectedDate = selectedDate,
                        dayTasks = currentDayTasks,
                        allTasks = allTasks,
                        chatHistory = chatHistory
                    )
                    chatHistory.add("assistant" to result.reply)
                    saveChatHistory(chatHistory)
                    tvHistoryAndAnswer.text = formatChatHistoryText(chatHistory)
                    scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }

                    if (result.triggerAutoCategorizePreview) {
                        pendingAutoCategoryApply = true
                        btnApplyAction.text = "Apply Auto-Categories"
                        btnApplyAction.visibility = View.VISIBLE
                    } else if (!result.suggestedNewTaskTitle.isNullOrBlank()) {
                        pendingAddTitle = result.suggestedNewTaskTitle
                        pendingAddCategory = result.suggestedNewTaskCategory
                        btnApplyAction.text = "Add Task: ${result.suggestedNewTaskTitle}"
                        btnApplyAction.visibility = View.VISIBLE
                    } else if (!result.suggestedCompleteTaskQuery.isNullOrBlank()) {
                        pendingCompleteQuery = result.suggestedCompleteTaskQuery
                        btnApplyAction.text = "Mark Done: ${result.suggestedCompleteTaskQuery}"
                        btnApplyAction.visibility = View.VISIBLE
                    }
                }
            }
        }

        onAssistantSpokenCallback = { spoken ->
            etQuestion.setText(spoken)
            executePrompt(spoken)
        }

        val btnVoiceLangToggle = Button(this).apply {
            text = if (voiceLangTag == "hi-IN") "HI" else "EN"
            isAllCaps = false
            setOnClickListener {
                voiceLangTag = if (voiceLangTag == "hi-IN") "en-IN" else "hi-IN"
                text = if (voiceLangTag == "hi-IN") "HI" else "EN"
                Toast.makeText(this@MainActivity, "Mic: $voiceLangTag", Toast.LENGTH_SHORT).show()
            }
        }

        val btnAssistantMic = Button(this).apply {
            text = getString(R.string.btn_mic)
            isAllCaps = false
            setOnClickListener {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLangTag)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.assistant_voice_prompt))
                }
                if (intent.resolveActivity(packageManager) != null) {
                    assistantVoiceLauncher.launch(intent)
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        "Voice input available nahi hai",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        inputRow.addView(etQuestion)
        inputRow.addView(btnVoiceLangToggle)
        inputRow.addView(btnAssistantMic)

        val btnStudy = Button(this).apply {
            text = getString(R.string.btn_study_guide)
            isAllCaps = false
            setOnClickListener { executePrompt("Kya padhne wala bacha hai aur kaise padhun?") }
        }
        val btnAutoCat = Button(this).apply {
            text = getString(R.string.btn_auto_categorize)
            isAllCaps = false
            setOnClickListener { executePrompt("Mere tasks ko automatic category mein daal do") }
        }
        val btnHistory = Button(this).apply {
            text = getString(R.string.btn_history)
            isAllCaps = false
            setOnClickListener { executePrompt("Maine tasks kab khatam kiye history batao") }
        }
        val btnSupport = Button(this).apply {
            text = getString(R.string.btn_support)
            isAllCaps = false
            setOnClickListener { executePrompt("Aaj kaam zyada lag raha hai aur thoda thak gayi hoon") }
        }

        quickRow1.addView(btnStudy)
        quickRow1.addView(btnAutoCat)
        quickRow2.addView(btnHistory)
        quickRow2.addView(btnSupport)

        root.addView(tvQuotaInfo)
        root.addView(inputRow)
        root.addView(quickRow1)
        root.addView(quickRow2)
        root.addView(scrollView)
        root.addView(btnApplyAction)
        root.addView(btnClearHistory)

        dialog.setOnDismissListener {
            onAssistantSpokenCallback = null
        }

        dialog.setTitle(getString(R.string.assistant_title, selectedDate))
        dialog.setView(root)
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.btn_send)) { _, _ -> }
        dialog.setButton(AlertDialog.BUTTON_NEGATIVE, getString(R.string.btn_close)) { d, _ -> d.dismiss() }

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                executePrompt(etQuestion.text.toString())
            }
        }
        dialog.show()
    }
}
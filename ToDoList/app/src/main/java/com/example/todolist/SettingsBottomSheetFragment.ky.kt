package com.example.todolist

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class SettingsBottomSheetFragment : BottomSheetDialogFragment() {

    private var btnExport: Button? = null
    private var btnImport: Button? = null
    private var btnClearCompleted: Button? = null
    private var btnSortTasks: Button? = null
    private var btnShareTasks: Button? = null
    private var btnSmartSplit: Button? = null
    private var btnAiAssistant: Button? = null
    private var btnChangeTheme: Button? = null
    private var btnChangeLanguage: Button? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.bottom_sheet_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        btnExport = view.findViewById(R.id.btnSheetExportJson)
        btnImport = view.findViewById(R.id.btnSheetImportJson)
        btnClearCompleted = view.findViewById(R.id.btnSheetClearCompleted)
        btnSortTasks = view.findViewById(R.id.btnSheetSortTasks)
        btnShareTasks = view.findViewById(R.id.btnSheetShareTasks)
        btnSmartSplit = view.findViewById(R.id.btnSheetSmartSplit)
        btnAiAssistant = view.findViewById(R.id.btnSheetAiAssistant)
        btnChangeTheme = view.findViewById(R.id.btnSheetChangeTheme)
        btnChangeLanguage = view.findViewById(R.id.btnSheetChangeLanguage)

        val hostActivity = activity as? MainActivity

        btnExport?.setOnClickListener {
            hostActivity?.exportTasksBackupFromSheet()
            dismiss()
        }

        btnImport?.setOnClickListener {
            hostActivity?.launchImportBackupFromSheet()
            dismiss()
        }

        btnClearCompleted?.setOnClickListener {
            hostActivity?.clearCompletedTasksFromSheet()
            dismiss()
        }

        btnSortTasks?.setOnClickListener {
            hostActivity?.showSortOptionsFromSheet()
            dismiss()
        }

        btnShareTasks?.setOnClickListener {
            hostActivity?.shareTasksFromSheet()
            dismiss()
        }

        btnSmartSplit?.setOnClickListener {
            hostActivity?.runSmartSplitFromSheet()
            dismiss()
        }

        btnAiAssistant?.setOnClickListener {
            hostActivity?.openAiAssistantDialog()
            dismiss()
        }

        btnChangeTheme?.setOnClickListener {
            hostActivity?.showThemePickerDialog()
            dismiss()
        }

        btnChangeLanguage?.setOnClickListener {
            hostActivity?.showLanguagePickerDialog()
            dismiss()
        }
    }

    override fun onDestroyView() {
        btnExport = null
        btnImport = null
        btnClearCompleted = null
        btnSortTasks = null
        btnShareTasks = null
        btnSmartSplit = null
        btnAiAssistant = null
        btnChangeTheme = null
        btnChangeLanguage = null
        super.onDestroyView()
    }
}
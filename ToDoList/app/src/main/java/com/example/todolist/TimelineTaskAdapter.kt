package com.example.todolist

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

class TimelineTaskAdapter(
    private val context: Context,
    private val tasks: List<Task>,
    private val selectedIds: Set<Int>,
    private val onToggleComplete: (Task) -> Unit,
    private val onCardClick: (Task) -> Unit,
    private val onCardLongClick: (Task) -> Unit
) : BaseAdapter() {

    override fun getCount(): Int = tasks.size

    override fun getItem(position: Int): Task = tasks[position]

    override fun getItemId(position: Int): Long = tasks[position].id.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: LayoutInflater.from(context)
            .inflate(R.layout.item_timeline_task, parent, false)

        val task = tasks[position]
        val isSelectedInMultiMode = selectedIds.contains(task.id)

        val tvTime = view.findViewById<TextView>(R.id.tvTaskTime)
        val lineTop = view.findViewById<View>(R.id.lineTop)
        val lineBottom = view.findViewById<View>(R.id.lineBottom)
        val ivCheck = view.findViewById<ImageView>(R.id.ivTaskCheck)
        val cardContainer = view.findViewById<LinearLayout>(R.id.taskCardContainer)
        val tvTopFocus = view.findViewById<TextView>(R.id.tvTopFocusBadge)
        val tvCategoryPill = view.findViewById<TextView>(R.id.tvTaskCategoryPill)
        val tvDuration = view.findViewById<TextView>(R.id.tvTaskDuration)
        val tvTitle = view.findViewById<TextView>(R.id.tvTimelineTaskTitle)

        tvTime.text = task.time ?: ""

        lineTop.visibility = if (position == 0) View.INVISIBLE else View.VISIBLE
        lineBottom.visibility = if (position == tasks.size - 1) View.INVISIBLE else View.VISIBLE

        tvTitle.text = task.title
        if (task.isCompleted) {
            ivCheck.setImageResource(R.drawable.ic_check_checked)
            tvTitle.paintFlags = tvTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            tvTitle.setTextColor(ContextCompat.getColor(context, R.color.textMuted))
        } else {
            ivCheck.setImageResource(R.drawable.ic_check_unchecked)
            tvTitle.paintFlags = tvTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            tvTitle.setTextColor(ContextCompat.getColor(context, R.color.textDark))
        }

        tvTopFocus.visibility = if (task.isTopFocus) View.VISIBLE else View.GONE

        tvCategoryPill.text = task.category
        val pillBgColor = when (task.category) {
            "Work" -> R.color.catWorkBg
            "Groceries" -> R.color.catGroceriesBg
            "Study" -> R.color.catStudyBg
            else -> R.color.catPersonalBg
        }
        tvCategoryPill.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, pillBgColor))

        if (!task.duration.isNullOrBlank()) {
            tvDuration.text = task.duration
            tvDuration.visibility = View.VISIBLE
        } else {
            tvDuration.visibility = View.GONE
        }

        if (isSelectedInMultiMode) {
            cardContainer.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.accentTerracottaLight)
            )
        } else {
            cardContainer.backgroundTintList = null
        }

        ivCheck.setOnClickListener { onToggleComplete(task) }
        cardContainer.setOnClickListener { onCardClick(task) }
        cardContainer.setOnLongClickListener {
            onCardLongClick(task)
            true
        }

        return view
    }
}
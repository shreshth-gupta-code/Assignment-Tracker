package com.example.widget

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.example.R
import com.example.data.AppDatabase
import com.example.data.Assignment
import kotlinx.coroutines.runBlocking
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AssignmentWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return AssignmentWidgetFactory(applicationContext)
    }
}

class AssignmentWidgetFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {

    private var assignmentList: List<Assignment> = emptyList()
    private var isTransparentTheme: Boolean = false

    override fun onCreate() {
        // Init cache
    }

    override fun onDataSetChanged() = runBlocking {
        try {
            val prefs = context.getSharedPreferences(
                AssignmentWidgetProvider.PREFS_NAME,
                Context.MODE_PRIVATE
            )
            val theme = prefs.getString(
                AssignmentWidgetProvider.KEY_WIDGET_THEME,
                AssignmentWidgetProvider.THEME_DEFAULT
            )
            isTransparentTheme = theme == AssignmentWidgetProvider.THEME_TRANSPARENT

            val db = AppDatabase.getDatabase(context)
            val dao = db.assignmentDao()
            assignmentList = dao.getPendingAssignmentsList()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        assignmentList = emptyList()
    }

    override fun getCount(): Int {
        return assignmentList.size
    }

    override fun getViewAt(position: Int): RemoteViews {
        if (position < 0 || position >= assignmentList.size) {
            return RemoteViews(context.packageName, R.layout.widget_item)
        }

        val task = assignmentList[position]
        val views = RemoteViews(context.packageName, R.layout.widget_item)

        // Bind titles
        views.setTextViewText(R.id.widget_task_title, task.name)
        
        // Format of date
        val sdf = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        views.setTextViewText(R.id.widget_task_date, "Deadline: ${sdf.format(Date(task.deadline))}")
        
        // Priority
        views.setTextViewText(R.id.widget_task_priority, task.priority.uppercase())

        val priorityColor = when (task.priority.lowercase()) {
            "high" -> 0xFFFF5252.toInt()
            "medium" -> 0xFFFFD740.toInt()
            else -> 0xFF69F0AE.toInt()
        }
        views.setTextColor(R.id.widget_task_priority, priorityColor)

        // Highlight overdue tasks warning red with warning symbol
        val isOverdue = task.deadline < System.currentTimeMillis()
        if (isOverdue) {
            val overdueBg = if (isTransparentTheme) {
                R.drawable.widget_item_overdue_transparent_bg
            } else {
                R.drawable.widget_item_overdue_bg
            }
            views.setInt(R.id.widget_task_row, "setBackgroundResource", overdueBg)
            views.setViewVisibility(R.id.widget_warning_icon, View.VISIBLE)
            views.setTextColor(R.id.widget_task_date, 0xFFFF8A80.toInt())
        } else {
            views.setInt(R.id.widget_task_row, "setBackgroundResource", R.drawable.widget_item_normal_bg)
            views.setViewVisibility(R.id.widget_warning_icon, View.GONE)
            views.setTextColor(R.id.widget_task_date, 0xFFCFD8DC.toInt())
        }

        // Create the fillInIntent to pass extra data to PendingIntentTemplate
        val fillInIntent = Intent().apply {
            putExtra(AssignmentWidgetProvider.EXTRA_TASK_ID, task.id)
        }
        views.setOnClickFillInIntent(R.id.widget_checkbox, fillInIntent)

        return views
    }

    override fun getLoadingView(): RemoteViews? {
        return null
    }

    override fun getViewTypeCount(): Int {
        return 1
    }

    override fun getItemId(position: Int): Long {
        return if (position >= 0 && position < assignmentList.size) {
            assignmentList[position].id
        } else {
            position.toLong()
        }
    }

    override fun hasStableIds(): Boolean {
        return true
    }
}

package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import com.example.MainActivity
import com.example.R
import com.example.data.AppDatabase
import com.example.data.Assignment
import com.example.data.AssignmentRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AssignmentWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        val db = AppDatabase.getDatabase(context)
        val dao = db.assignmentDao()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val pendingList = dao.getPendingAssignmentsList()
                val completedList = dao.getCompletedAssignmentsList()
                appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_list)
                for (appWidgetId in appWidgetIds) {
                    updateAppWidget(context, appWidgetManager, appWidgetId, pendingList, completedList)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_COMPLETE_TASK) {
            val pendingResult = goAsync()
            val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
            if (taskId != -1L) {
                val db = AppDatabase.getDatabase(context)
                val dao = db.assignmentDao()
                val repository = AssignmentRepository(context, dao)
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val task = dao.getAssignmentById(taskId)
                        if (task != null) {
                            repository.update(task.copy(isCompleted = true))
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    } finally {
                        pendingResult.finish()
                    }
                }
            } else {
                pendingResult.finish()
            }
        } else if (AppWidgetManager.ACTION_APPWIDGET_UPDATE == intent.action) {
            val pendingResult = goAsync()
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val db = AppDatabase.getDatabase(context)
            val dao = db.assignmentDao()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val pendingList = dao.getPendingAssignmentsList()
                    val completedList = dao.getCompletedAssignmentsList()
                    val appWidgetIds = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
                        ?: appWidgetManager.getAppWidgetIds(
                            ComponentName(context, AssignmentWidgetProvider::class.java)
                        )
                    appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_list)
                    for (appWidgetId in appWidgetIds) {
                        updateAppWidget(context, appWidgetManager, appWidgetId, pendingList, completedList)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    pendingResult.finish()
                }
            }
        } else {
            super.onReceive(context, intent)
        }
    }

    companion object {
        const val ACTION_COMPLETE_TASK = "com.example.widget.ACTION_COMPLETE_TASK"
        const val EXTRA_TASK_ID = "com.example.widget.EXTRA_TASK_ID"
        const val PREFS_NAME = "assignment_tracker_settings"
        const val KEY_WIDGET_THEME = "widget_theme"
        const val KEY_WIDGET_OPACITY = "widget_opacity"
        const val THEME_DEFAULT = "default"
        const val THEME_TRANSPARENT = "transparent"

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            pendingList: List<Assignment>,
            completedList: List<Assignment>
        ) {
            try {
                val views = RemoteViews(context.packageName, R.layout.widget_layout)

                // Read widget theme & opacity preferences
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val widgetTheme = prefs.getString(KEY_WIDGET_THEME, THEME_DEFAULT) ?: THEME_DEFAULT
                val widgetOpacity = prefs.getInt(KEY_WIDGET_OPACITY, 25)
                val isTransparent = widgetTheme == THEME_TRANSPARENT

                val bgDrawable = if (isTransparent) {
                    when {
                        widgetOpacity < 15 -> R.drawable.widget_shape_transparent_clear
                        widgetOpacity < 40 -> R.drawable.widget_shape_transparent_25
                        widgetOpacity < 65 -> R.drawable.widget_shape_transparent_50
                        else -> R.drawable.widget_shape_transparent_75
                    }
                } else {
                    R.drawable.widget_shape_bg
                }
                views.setInt(R.id.widget_background, "setBackgroundResource", bgDrawable)

                val dividerColor = if (isTransparent) 0x38FFFFFF else 0x15FFFFFF
                views.setInt(R.id.widget_divider, "setBackgroundColor", dividerColor)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val trackColor = if (isTransparent) 0x4DFFFFFF else 0x33FFFFFF
                    views.setColorStateList(
                        R.id.widget_progress_bar,
                        "setProgressBackgroundTintList",
                        ColorStateList.valueOf(trackColor)
                    )
                }

                // Setup Widget click to open Main app activity
                val intent = Intent(context, MainActivity::class.java)
                val pendingIntent = PendingIntent.getActivity(
                    context,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_background, pendingIntent)

                val count = pendingList.size
                views.setTextViewText(R.id.widget_count, "$count Pending")

                // Compute progress percentage
                val totalCount = pendingList.size + completedList.size
                val progressPercent = if (totalCount > 0) (completedList.size * 100) / totalCount else 0
                views.setProgressBar(R.id.widget_progress_bar, 100, progressPercent, false)
                views.setTextViewText(R.id.widget_progress_text, "$progressPercent%")

                // Bind the scrollable ListView to AssignmentWidgetService
                val serviceIntent = Intent(context, AssignmentWidgetService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    data = toUri(Intent.URI_INTENT_SCHEME).toUri() // Unique string to bypass adapter cache
                }
                views.setRemoteAdapter(R.id.widget_list, serviceIntent)
                views.setEmptyView(R.id.widget_list, R.id.widget_empty_text)

                // Set PendingIntent Template for completing tasks from the ListView items.
                // Must be FLAG_MUTABLE so the system can fill in the task ID from our list item.
                val clickIntent = Intent(context, AssignmentWidgetProvider::class.java).apply {
                    action = ACTION_COMPLETE_TASK
                }
                val clickPendingIntent = PendingIntent.getBroadcast(
                    context,
                    0,
                    clickIntent,
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                views.setPendingIntentTemplate(R.id.widget_list, clickPendingIntent)

                appWidgetManager.updateAppWidget(appWidgetId, views)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}

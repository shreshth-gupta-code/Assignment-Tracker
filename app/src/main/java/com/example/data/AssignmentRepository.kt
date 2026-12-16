package com.example.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.receiver.AssignmentAlarmReceiver
import com.example.widget.AssignmentWidgetProvider
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.Flow

class AssignmentRepository(private val context: Context, private val dao: AssignmentDao) {

    val allAssignments: Flow<List<Assignment>> = dao.getAllAssignments()
    val pendingAssignments: Flow<List<Assignment>> = dao.getPendingAssignments()
    val completedAssignments: Flow<List<Assignment>> = dao.getCompletedAssignments()

    suspend fun getAssignmentById(id: Long): Assignment? = dao.getAssignmentById(id)

    suspend fun insert(assignment: Assignment): Long {
        val id = dao.insertAssignment(assignment)
        val savedAssignment = assignment.copy(id = id)
        
        // Handle Alarm Scheduling
        if (savedAssignment.hasAlarm) {
            scheduleAlarm(savedAssignment)
        }
        
        // Handle Widget Update
        updateWidget()
        return id
    }

    suspend fun update(assignment: Assignment) {
        dao.updateAssignment(assignment)
        
        // Handle Alarm Scheduling
        if (assignment.isCompleted || !assignment.hasAlarm) {
            cancelAlarm(assignment)
        } else {
            scheduleAlarm(assignment)
        }

        // Handle Widget Update
        updateWidget()
    }

    suspend fun delete(assignment: Assignment) {
        dao.deleteAssignment(assignment)
        cancelAlarm(assignment)
        
        // Handle Widget Update
        updateWidget()
    }

    private fun parseAlertTimes(alertTimesStr: String?): List<Long> {
        if (alertTimesStr.isNullOrBlank()) return emptyList()
        return alertTimesStr.split(",").mapNotNull { it.trim().toLongOrNull() }.sorted()
    }

    fun scheduleAlarm(assignment: Assignment) {
        cancelAlarm(assignment)

        if (assignment.isCompleted) {
            return
        }

        val alarmTimes = parseAlertTimes(assignment.alertTimesStr)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        alarmTimes.forEachIndexed { index, alarmTime ->
            if (alarmTime <= System.currentTimeMillis()) {
                // Already in the past
                return@forEachIndexed
            }

            val intent = Intent(context, AssignmentAlarmReceiver::class.java).apply {
                putExtra("assignment_id", assignment.id)
                putExtra("assignment_name", assignment.name)
                putExtra("assignment_desc", assignment.description)
                putExtra("assignment_deadline", assignment.deadline)
            }

            val requestCode = assignment.id.toInt() * 100 + index
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            try {
                // Under Doze/App Standby, setAlarmClock is the ultimate exact alarm that NEVER experiences delays.
                val showIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                val showPendingIntent = PendingIntent.getActivity(
                    context,
                    requestCode,
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val alarmClockInfo = AlarmManager.AlarmClockInfo(alarmTime, showPendingIntent)
                alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
            } catch (e: Exception) {
                // Safe fallback if AlarmClock mode is not permitted or fails
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            alarmTime,
                            pendingIntent
                        )
                    } else {
                        alarmManager.setExact(
                            AlarmManager.RTC_WAKEUP,
                            alarmTime,
                            pendingIntent
                        )
                    }
                } catch (ex: Exception) {
                    // Final fallback - inexact alarm
                    alarmManager.set(
                        AlarmManager.RTC_WAKEUP,
                        alarmTime,
                        pendingIntent
                    )
                }
            }
        }
    }

    fun cancelAlarm(assignment: Assignment) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        // Cancel legacy single alarm (if any)
        val legacyIntent = Intent(context, AssignmentAlarmReceiver::class.java)
        val legacyPending = PendingIntent.getBroadcast(
            context,
            assignment.id.toInt(),
            legacyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(legacyPending)
        legacyPending.cancel()

        // Cancel dynamic alert alarms up to index 50
        for (i in 0 until 50) {
            val intent = Intent(context, AssignmentAlarmReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                assignment.id.toInt() * 100 + i,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    suspend fun updateWidget() {
        try {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val ids = appWidgetManager.getAppWidgetIds(
                ComponentName(context, AssignmentWidgetProvider::class.java)
            )
            if (ids.isNotEmpty()) {
                val pendingList = dao.getPendingAssignmentsList()
                val completedList = dao.getCompletedAssignmentsList()
                appWidgetManager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
                for (appWidgetId in ids) {
                    AssignmentWidgetProvider.updateAppWidget(context, appWidgetManager, appWidgetId, pendingList, completedList)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun deleteCompletedOlderThan(currentTime: Long, daysInMs: Long) {
        dao.deleteCompletedOlderThan(currentTime, daysInMs)
        updateWidget()
    }
}

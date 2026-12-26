package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.Assignment
import com.example.data.AssignmentRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

import java.util.Calendar

class AssignmentViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: AssignmentRepository

    val pendingAssignments: StateFlow<List<Assignment>>
    val completedAssignments: StateFlow<List<Assignment>>

    init {
        val database = AppDatabase.getDatabase(application)
        repository = AssignmentRepository(application, database.assignmentDao())
        
        pendingAssignments = repository.pendingAssignments
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

        completedAssignments = repository.completedAssignments
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

        runAutoDelete()
    }

    fun runAutoDelete() {
        viewModelScope.launch {
            val sharedPreferences = getApplication<Application>().getSharedPreferences("assignment_tracker_settings", Context.MODE_PRIVATE)
            val enabled = sharedPreferences.getBoolean("auto_delete_enabled", false)
            if (enabled) {
                val days = sharedPreferences.getInt("auto_delete_days", 30)
                val daysInMs = days * 24 * 60 * 60 * 1000L
                repository.deleteCompletedOlderThan(System.currentTimeMillis(), daysInMs)
            }
        }
    }

    fun addAssignment(
        name: String,
        description: String,
        deadline: Long,
        hasAlarm: Boolean,
        alarmMinutesBefore: Int,
        priority: String,
        alertTimesStr: String,
        hasRepeat: Boolean = false,
        repeatDeadline: Long = 0L
    ) {
        viewModelScope.launch {
            val assignment = Assignment(
                name = name,
                description = description,
                deadline = deadline,
                isCompleted = false,
                hasAlarm = hasAlarm,
                alarmMinutesBefore = alarmMinutesBefore,
                priority = priority,
                alertTimesStr = alertTimesStr,
                hasRepeat = hasRepeat,
                repeatDeadline = repeatDeadline
            )
            repository.insert(assignment)

            if (hasRepeat) {
                // Create repeated assignment
                val shiftMs = repeatDeadline - deadline
                val repeatedAlertTimesStr = if (alertTimesStr.isNotBlank()) {
                    alertTimesStr.split(",")
                        .mapNotNull { it.trim().toLongOrNull() }
                        .map { it + shiftMs }
                        .joinToString(",")
                } else {
                    ""
                }

                val nextDayCal = Calendar.getInstance().apply {
                    timeInMillis = repeatDeadline + 24 * 60 * 60 * 1000L
                }
                val repeatedRepeatDeadline = nextDayCal.timeInMillis

                val repeatAssignment = Assignment(
                    name = name,
                    description = description,
                    deadline = repeatDeadline,
                    isCompleted = false,
                    hasAlarm = hasAlarm,
                    alarmMinutesBefore = alarmMinutesBefore,
                    priority = priority,
                    alertTimesStr = repeatedAlertTimesStr,
                    hasRepeat = false,
                    repeatDeadline = repeatedRepeatDeadline
                )
                repository.insert(repeatAssignment)
            }
        }
    }

    fun updateAssignment(assignment: Assignment) {
        viewModelScope.launch {
            val oldAssignment = repository.getAssignmentById(assignment.id)
            repository.update(assignment)

            if (assignment.hasRepeat && (oldAssignment == null || !oldAssignment.hasRepeat || oldAssignment.repeatDeadline != assignment.repeatDeadline)) {
                // Create repeated assignment
                val shiftMs = assignment.repeatDeadline - assignment.deadline
                val repeatedAlertTimesStr = if (assignment.alertTimesStr.isNotBlank()) {
                    assignment.alertTimesStr.split(",")
                        .mapNotNull { it.trim().toLongOrNull() }
                        .map { it + shiftMs }
                        .joinToString(",")
                } else {
                    ""
                }

                val nextDayCal = Calendar.getInstance().apply {
                    timeInMillis = assignment.repeatDeadline + 24 * 60 * 60 * 1000L
                }
                val repeatedRepeatDeadline = nextDayCal.timeInMillis

                val repeatAssignment = Assignment(
                    name = assignment.name,
                    description = assignment.description,
                    deadline = assignment.repeatDeadline,
                    isCompleted = false,
                    hasAlarm = assignment.hasAlarm,
                    alarmMinutesBefore = assignment.alarmMinutesBefore,
                    priority = assignment.priority,
                    alertTimesStr = repeatedAlertTimesStr,
                    hasRepeat = false,
                    repeatDeadline = repeatedRepeatDeadline
                )
                repository.insert(repeatAssignment)
            }
        }
    }

    fun deleteAssignment(assignment: Assignment) {
        viewModelScope.launch {
            repository.delete(assignment)
        }
    }

    fun toggleCompleted(assignment: Assignment) {
        viewModelScope.launch {
            val updated = assignment.copy(isCompleted = !assignment.isCompleted)
            repository.update(updated)
            if (updated.isCompleted) {
                runAutoDelete()
            }
        }
    }

    fun refreshWidgets() {
        viewModelScope.launch {
            repository.updateWidget()
        }
    }
}

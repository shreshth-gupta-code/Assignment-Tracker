package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.io.Serializable

@Entity(tableName = "assignments")
data class Assignment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val deadline: Long, // timestamp in ms
    val isCompleted: Boolean = false,
    val hasAlarm: Boolean = false,
    val alarmMinutesBefore: Int = 0, // minutes before deadline to trigger the alarm
    val priority: String = "Medium",
    val alertTimesStr: String = "",
    val hasRepeat: Boolean = false,
    val repeatDeadline: Long = 0L
) : Serializable

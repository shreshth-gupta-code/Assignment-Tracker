package com.example.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import com.example.MainActivity

object AlarmPlayerManager {
    private var mediaPlayer: MediaPlayer? = null
    private var ringtone: Ringtone? = null
    private val autoStopHandler = Handler(Looper.getMainLooper())
    private var autoStopRunnable: Runnable? = null

    private fun getVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    @Synchronized
    fun startAlarm(context: Context, toneUriString: String?, alarmVolume: Float, durationSeconds: Int, alarmMode: String) {
        stopAlarm(context)

        val runnable = Runnable {
            stopAlarm(context)
        }
        autoStopRunnable = runnable

        if (alarmMode == "vibration") {
            try {
                getVibrator(context)?.let { v ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val pattern = longArrayOf(0, 500, 500)
                        v.vibrate(VibrationEffect.createWaveform(pattern, 0))
                    } else {
                        @Suppress("DEPRECATION")
                        v.vibrate(longArrayOf(0, 500, 500), 0)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            autoStopHandler.postDelayed(runnable, durationSeconds * 1000L)
            return
        }

        try {
            val audioUri = if (alarmMode == "custom" && !toneUriString.isNullOrBlank()) {
                toneUriString.toUri()
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            }

            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val player = MediaPlayer().apply {
                setDataSource(context, audioUri)
                setAudioAttributes(audioAttributes)
                setVolume(alarmVolume, alarmVolume)
                isLooping = true
                setOnPreparedListener { mp ->
                    mp.start()
                }
                prepareAsync()
            }
            mediaPlayer = player

            // Also trigger vibration in alarm/custom mode
            try {
                getVibrator(context)?.let { v ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val pattern = longArrayOf(0, 500, 500)
                        v.vibrate(VibrationEffect.createWaveform(pattern, 0))
                    } else {
                        @Suppress("DEPRECATION")
                        v.vibrate(longArrayOf(0, 500, 500), 0)
                    }
                }
            } catch (ex: Exception) {
                ex.printStackTrace()
            }

            autoStopHandler.postDelayed(runnable, durationSeconds * 1000L)
        } catch (e: Exception) {
            e.printStackTrace()
            try {
                val fallbackUri = if (alarmMode == "custom" && !toneUriString.isNullOrBlank()) {
                    toneUriString.toUri()
                } else {
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                }
                Thread {
                    try {
                        val rt = RingtoneManager.getRingtone(context, fallbackUri)
                        if (rt != null) {
                            synchronized(this) {
                                ringtone = rt
                            }
                            rt.play()
                        }
                    } catch (ex: Exception) {
                        ex.printStackTrace()
                    }
                }.start()
                autoStopHandler.postDelayed(runnable, durationSeconds * 1000L)
            } catch (ex: Exception) {
                ex.printStackTrace()
            }
        }
    }

    @Synchronized
    fun stopAlarm(context: Context? = null) {
        autoStopRunnable?.let {
            autoStopHandler.removeCallbacks(it)
            autoStopRunnable = null
        }

        try {
            context?.let { ctx ->
                getVibrator(ctx)?.cancel()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        try {
            mediaPlayer?.let {
                if (it.isPlaying) {
                    it.stop()
                }
                it.release()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            mediaPlayer = null
        }

        try {
            ringtone?.let {
                if (it.isPlaying) {
                    it.stop()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            ringtone = null
        }
    }
}

class AssignmentAlarmReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_STOP_ALARM = "com.example.receiver.ACTION_STOP_ALARM"
        const val EXTRA_ASSIGNMENT_ID = "assignment_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        
        if (action == ACTION_STOP_ALARM) {
            // Stop the playing sound!
            AlarmPlayerManager.stopAlarm(context)
            
            // Cancel the notification
            val assignmentId = intent.getLongExtra(EXTRA_ASSIGNMENT_ID, -1)
            if (assignmentId != -1L) {
                val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.cancel(assignmentId.toInt())
            }
            return
        }

        val assignmentId = intent.getLongExtra("assignment_id", -1)
        val name = intent.getStringExtra("assignment_name") ?: "Assignment"
        val desc = intent.getStringExtra("assignment_desc") ?: "Deadline warning trigger!"

        // 1. Load User Alarm Settings from SharedPreferences
        val sharedPreferences = context.getSharedPreferences("assignment_tracker_settings", Context.MODE_PRIVATE)
        val alarmVolume = sharedPreferences.getFloat("alarm_volume", 0.8f)
        val buzzDurationSeconds = sharedPreferences.getInt("alarm_buzz_duration", 8)
        val toneUriString = sharedPreferences.getString("alarm_tone_uri", null)
        val alarmMode = sharedPreferences.getString("alarm_mode", "alarm") ?: "alarm"

        // 2. Play Alarm (Audible and/or Vibration)
        AlarmPlayerManager.startAlarm(context, toneUriString, alarmVolume, buzzDurationSeconds, alarmMode)

        // 3. Build and Post the Push-Style Notification
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "assignment_alarms_channel"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Assignment Alarms & Deadlines",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Audible alarms and push announcements for upcoming assignments"
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            assignmentId.toInt(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Stop Buzzing PendingIntent
        val stopIntent = Intent(context, AssignmentAlarmReceiver::class.java).apply {
            setAction(ACTION_STOP_ALARM)
            putExtra(EXTRA_ASSIGNMENT_ID, assignmentId)
        }
        val stopPendingIntent = PendingIntent.getBroadcast(
            context,
            assignmentId.toInt(),
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("⏰ Alarm: $name")
            .setContentText(desc)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setVibrate(longArrayOf(0, 500, 200, 500, 200, 500))
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop Buzzing",
                stopPendingIntent
            )
            .build()

        notificationManager.notify(assignmentId.toInt(), notification)
    }
}

package com.example.planner

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LocalSettingsStore
import com.example.data.PlannerDateUtils
import java.util.Calendar

object EveningPlanScheduler {
    const val CHANNEL_ID = "evening_plan_checkin"
    const val NOTIFICATION_ID = 4201
    const val EXTRA_OPEN_PLANNER = "com.example.EXTRA_OPEN_PLANNER"
    private const val REQUEST_CODE_ALARM = 4200

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Next-Day Planning Check-In",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Daily reminder at your chosen time to plan tomorrow around your timetable."
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun scheduleDailyCheckIn(context: Context, enabled: Boolean, promptMinutes: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildAlarmPendingIntent(context)

        if (!enabled) {
            alarmManager.cancel(pendingIntent)
            return
        }

        val triggerMillis = computeNextTriggerMillis(promptMinutes)
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerMillis,
            pendingIntent
        )
    }

    fun computeNextTriggerMillis(
        promptMinutes: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val clamped = promptMinutes.coerceIn(0, 1439)
        val hour = clamped / 60
        val minute = clamped % 60
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    fun showCheckInNotification(context: Context, forcePreview: Boolean = false): Boolean {
        ensureNotificationChannel(context)
        if (!hasNotificationPermission(context)) return false

        val store = LocalSettingsStore(context)
        val tomorrowKey = PlannerDateUtils.tomorrowDateKey()
        if (!forcePreview && store.getConfirmedPlanDate() == tomorrowKey) {
            // Tomorrow is already planned & confirmed — stay quiet!
            return false
        }

        val tomorrowLabel = PlannerDateUtils.tomorrowDisplayLabel()
        val hasFreshMeta = store.getTomorrowMetaDate() == tomorrowKey
        val timetableCount = if (hasFreshMeta) store.getTomorrowTimetableCount() else 0
        val firstSession = if (hasFreshMeta) store.getTomorrowFirstSessionLabel() else ""

        val title = if (timetableCount > 0) {
            "Plan $tomorrowLabel ($timetableCount timetable ${if (timetableCount == 1) "session" else "sessions"})"
        } else {
            "Ready to set tomorrow's plan?"
        }

        val body = when {
            timetableCount > 0 && firstSession.isNotBlank() ->
                "First session: $firstSession. Tap to arrange your tasks in the open windows."
            timetableCount > 0 ->
                "Your timetable for tomorrow is loaded. Tap to suggest or set your focus blocks."
            else ->
                "Take 60 seconds to outline tomorrow's schedule and top priorities."
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_PLANNER, true)
        }
        val tapPendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_folio_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(tapPendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, EveningPlanReceiver::class.java).apply {
            action = EveningPlanReceiver.ACTION_EVENING_CHECKIN
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

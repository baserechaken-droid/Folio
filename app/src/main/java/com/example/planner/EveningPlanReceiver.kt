package com.example.planner

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.LocalSettingsStore

class EveningPlanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val store = LocalSettingsStore(context)
        val settings = store.load()
        if (!settings.eveningPromptEnabled) return

        when (intent?.action) {
            ACTION_EVENING_CHECKIN -> {
                EveningPlanScheduler.showCheckInNotification(context, forcePreview = false)
                // Re-arm for tomorrow at the exact configured hour/minute
                EveningPlanScheduler.scheduleDailyCheckIn(
                    context = context,
                    enabled = true,
                    promptMinutes = settings.eveningPromptMinutes
                )
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                EveningPlanScheduler.scheduleDailyCheckIn(
                    context = context,
                    enabled = true,
                    promptMinutes = settings.eveningPromptMinutes
                )
            }
        }
    }

    companion object {
        const val ACTION_EVENING_CHECKIN = "com.example.planner.ACTION_EVENING_CHECKIN"
    }
}

package com.cj.tapblok

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Re-arms the schedule's alarms when Android has dropped or downgraded them outside a reboot:
 *
 * - After an app update. Installing a version without USE_EXACT_ALARM makes Android revoke
 *   exact alarms and cancel the ones already set, so a schedule would silently stop.
 * - When the user grants "Alarms & reminders", so alarms set inexact while it was off
 *   become exact again.
 *
 * Both are system broadcasts, so the receiver needs no export.
 */
class ScheduleRearmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                Log.d("ScheduleRearmReceiver", "Re-arming schedule alarms (${intent.action}).")
                ScheduleManager.reschedule(context)
            }
        }
    }
}

package com.arn.scrobble.media

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.arn.scrobble.utils.AndroidStuff

// the scrobble submission loop lives inside the scrobbler process, which the OS
// can freeze when cached (seen on Android 16 QPR2, isFrozen=true in dumpsys).
// a wakeup alarm is one of the things that gets a frozen process scheduled again,
// so the loop can actually reach the submit time instead of stalling until the
// next notification/session event happens to unfreeze it.

private fun wakeupIntent(context: Context, requestCode: Int): PendingIntent {
    // no extras on purpose, PlayingTrackEventReceiver ignores intents without an event
    val intent = Intent(context, PlayingTrackEventReceiver::class.java)

    return PendingIntent.getBroadcast(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

actual fun scheduleScrobbleWakeup(requestCode: Int, atElapsedRealtimeMs: Long) {
    val context = AndroidStuff.applicationContext
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return

    // allowWhileIdle is enough, exact alarms would need an extra permission
    // and the tick loop still decides the precise submit moment anyway
    alarmManager.setAndAllowWhileIdle(
        AlarmManager.ELAPSED_REALTIME_WAKEUP,
        atElapsedRealtimeMs,
        wakeupIntent(context, requestCode)
    )
}

actual fun cancelScrobbleWakeup(requestCode: Int) {
    val context = AndroidStuff.applicationContext
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return

    val intent = Intent(context, PlayingTrackEventReceiver::class.java)
    val pendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
    ) ?: return

    alarmManager.cancel(pendingIntent)
}

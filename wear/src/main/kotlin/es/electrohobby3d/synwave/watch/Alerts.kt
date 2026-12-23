// =============================================================================
// SYNWAVE - Alerts.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package es.electrohobby3d.synwave.watch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import synwave.watch.AlarmChange
import synwave.watch.AlarmItem
import synwave.watch.CHECKS_BEFORE_OFFLINE
import synwave.watch.Outcome
import synwave.watch.PinnedTransport
import synwave.watch.Problem
import synwave.watch.ServerClient
import synwave.watch.Summary
import synwave.watch.alarmChange
import synwave.watch.isGrave
import synwave.watch.parseAddress
import synwave.watch.vibrationOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

private const val WORK = "synwave-alarms"
private const val CHANNEL_GRAVE = "alarms_grave"
private const val CHANNEL_OTHER = "alarms_other"
private const val CHANNEL_LINK = "link"
private const val ALARM_ID = 1
private const val LINK_ID = 2

/**
 * What the watch tells the person. With the screen open a new alarm vibrates; with the application closed, and only when
 * switched on, a check every 15 minutes (the shortest period Android allows, longer while the watch sleeps) raises a
 * notification. It is a help, not a safety alarm.
 */
internal object Alerts {
    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun allowed(context: Context): Boolean = manager(context).areNotificationsEnabled()

    /** Starts or stops the checks to match the switch and the session. */
    fun sync(context: Context) {
        val store = Store(context)
        val work = WorkManager.getInstance(context)
        if (store.alerts && store.token() != null) {
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<AlarmWorker>(15, TimeUnit.MINUTES).build())
        } else {
            work.cancelUniqueWork(WORK)
        }
    }

    /** The session ended or another arrived: nothing is left on the watch of what was before. */
    fun sessionChanged(context: Context) {
        manager(context).cancelAll()
        sync(context)
        complication(context)
    }

    /** Keeps what a reading says and answers what is new in it. */
    fun remember(context: Context, summary: Summary): AlarmChange {
        val store = Store(context)
        val change = alarmChange(store.seen, summary.alarms)
        store.keepReading(change.seen, summary.alarms.size, System.currentTimeMillis())
        change.withdraw.forEach { manager(context).cancel(it, ALARM_ID) }
        manager(context).cancel(LINK_ID)
        complication(context)
        return change
    }

    /** With the screen open: the gravest of the new alarms gives the pattern. */
    fun vibrate(context: Context, alarms: List<AlarmItem>) {
        val first = alarms.firstOrNull() ?: return
        context.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(vibrationOf(first.severity), -1))
    }

    fun announce(context: Context, alarms: List<AlarmItem>) {
        channels(context)
        for (alarm in alarms) {
            val channel = if (isGrave(alarm.severity)) CHANNEL_GRAVE else CHANNEL_OTHER
            manager(context).notify(alarm.id, ALARM_ID, notice(context, channel, context.getString(R.string.notice_alarm, alarm.severity), alarm.code))
        }
    }

    fun warnLink(context: Context, text: Int) {
        channels(context)
        manager(context).notify(LINK_ID, notice(context, CHANNEL_LINK, context.getString(R.string.app_name), context.getString(text)))
    }

    private fun complication(context: Context) {
        ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, AlarmComplication::class.java)).requestUpdateAll()
    }

    /** On Android the vibration and the importance belong to the channel. */
    private fun channels(context: Context) {
        val all = listOf(
            Triple(CHANNEL_GRAVE, R.string.channel_grave, "CRITICAL"),
            Triple(CHANNEL_OTHER, R.string.channel_other, "WARNING"),
            Triple(CHANNEL_LINK, R.string.channel_link, "WARNING"),
        )
        for ((id, name, severity) in all) {
            val channel = NotificationChannel(id, context.getString(name), NotificationManager.IMPORTANCE_HIGH)
            channel.enableVibration(true)
            channel.vibrationPattern = vibrationOf(severity)
            manager(context).createNotificationChannel(channel)
        }
    }

    fun open(context: Context): PendingIntent =
        PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun notice(context: Context, channel: String, title: String, text: String): Notification = Notification.Builder(context, channel)
        .setSmallIcon(android.R.drawable.ic_dialog_alert)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(Notification.BigTextStyle().bigText(text))
        .setCategory(Notification.CATEGORY_ALARM)
        .setContentIntent(open(context))
        .setAutoCancel(true)
        .build()
}

/** One check of the server with the application closed. It only reads. */
class AlarmWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val store = Store(context)
        val token = store.token()
        val address = parseAddress(store.address)
        if (!store.alerts || token == null || address == null) {
            Alerts.sync(context)
            return@withContext Result.success()
        }
        val answer = ServerClient(PinnedTransport(address, store.fingerprint)).read(token)
        // A sign-out, or another server, may have arrived while the answer was on its way.
        if (store.token() != token) return@withContext Result.success()
        when (answer) {
            is Outcome.Ok -> {
                store.failedChecks = 0
                Alerts.announce(context, Alerts.remember(context, answer.value).announce)
            }
            is Outcome.Failed -> if (answer.problem == Problem.SIGNED_OUT) {
                store.drop()
                Alerts.sessionChanged(context)
                Alerts.warnLink(context, R.string.notice_signed_out)
            } else {
                store.failedChecks += 1
                if (store.failedChecks == CHECKS_BEFORE_OFFLINE) Alerts.warnLink(context, R.string.notice_offline)
            }
        }
        Result.success()
    }
}

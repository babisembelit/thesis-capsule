package com.thesis_capsule.capsule

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.thesis_capsule.MainActivity
import com.thesis_capsule.R
import com.thesis_capsule.ThesisCapsuleApp
import com.thesis_capsule.server.Server
import com.thesis_capsule.server.ServerException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

private const val ID = "id"
private const val REMIND = "remind"
private const val MARK = "mark"
private const val DAY_MS = 24 * 60 * 60_000L
private const val CHANNEL = "opening"

/** Long enough for the marks to be final, and for CoinGecko's newest prices to be in. */
private const val MARK_AFTER_MS = SETTLING_MS + 60_000

/**
 * Sets two alarms per capsule: one for the reminder when its time comes, one soon after to mark its
 * claims. Android holds back background work of apps that are rarely opened, and a capsule can wait
 * for months, so alarms do this instead.
 */
class Reminders(
    private val context: Context,
    private val store: CapsuleStore,
    private val server: Server,
    private val marker: Marker,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val done = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    /** Plans every capsule, now and as capsules are added. */
    suspend fun follow() {
        store.load()
        store.capsules.filterNotNull()
            .distinctUntilChangedBy { all -> all.map { it.id } }
            .collect(::plan)
    }

    /** Android forgets alarms when the phone restarts or the app is updated. */
    suspend fun planAgain() {
        store.load()
        plan(store.capsules.value.orEmpty())
    }

    private fun plan(all: List<Capsule>) = all.forEach {
        planReminder(it)
        planMarks(it)
    }

    private fun planReminder(capsule: Capsule) {
        val opensAt = capsule.content.opensAt
        if (done.contains(capsule.id) || (capsule.isOpen && opensAt <= System.currentTimeMillis())) return
        setAlarm(REMIND, capsule.id, opensAt) // If it passed while the phone was off, this fires at once.
    }

    private fun planMarks(capsule: Capsule) {
        val time = capsule.content.opensAt + MARK_AFTER_MS
        // After a day CoinGecko's 5-minute prices are gone, and marking can wait until the capsule is opened.
        if (time < System.currentTimeMillis() - DAY_MS || capsule.results.size == capsule.content.claims.size) return
        setAlarm(MARK, capsule.id, time)
    }

    private fun setAlarm(step: String, id: String, time: Long) {
        val intent = Intent(context, ReminderReceiver::class.java).setData(Uri.fromParts(step, id, null))
        fun alarm(code: Int) =
            PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // The first is at most 10 minutes late, but waits while the phone sleeps deeply. The second can
        // be an hour late, but wakes the phone. Both steps do nothing the second time.
        alarms.setWindow(AlarmManager.RTC_WAKEUP, time, TimeUnit.MINUTES.toMillis(10), alarm(0))
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarm(1))
    }

    /** Removes the reminder once its capsule is open. */
    fun clear(id: String) = NotificationManagerCompat.from(context).cancel(id, 0)

    /** Says that a capsule can be opened. The claims are not named: others may see the screen. */
    suspend fun remind(id: String) {
        store.load()
        val capsule = store.capsules.value.orEmpty().find { it.id == id } ?: return
        synchronized(done) {
            if (done.contains(id)) return
            done.edit { putBoolean(id, true) }
        }
        show(capsule)
    }

    /** Marks the claims now, or as soon as there is a connection. They stay hidden until it is opened. */
    suspend fun mark(id: String) {
        if (withTimeoutOrNull(8_000) { markClaims(id) } == true) return
        val work = OneTimeWorkRequestBuilder<MarkWorker>()
            .setInputData(workDataOf(ID to id))
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("mark-$id", ExistingWorkPolicy.KEEP, work)
    }

    /** False if CoinGecko's numbers could not be read. */
    suspend fun markClaims(id: String): Boolean {
        store.load()
        val capsule = store.capsules.value.orEmpty().find { it.id == id } ?: return true
        if (capsule.results.size == capsule.content.claims.size) return true
        return try {
            marker.mark(capsule, today = { server.token(capsule.content.numbers.id) })
            true
        } catch (e: ServerException) {
            false
        }
    }

    @SuppressLint("MissingPermission") // Checked by areNotificationsEnabled.
    private fun show(capsule: Capsule) {
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Capsules ready to open", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val name = capsule.content.numbers.name
        val open = PendingIntent.getActivity(
            context,
            capsule.id.hashCode(),
            MainActivity.intent(context, capsule.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (capsule.isOpen) "Your $name claims are due" else "Your $name capsule is ready to open")
            .setContentText(
                when {
                    capsule.isOpen -> "See if you were right."
                    capsule.content.audioSha256 != null -> "Hear what you said, and see if you were right."
                    else -> "Read what you wrote, and see if you were right."
                },
            )
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        notifications.notify(capsule.id, 0, notification)
    }
}

/** Runs when a capsule's time comes, and after a restart or an update of the app. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as ThesisCapsuleApp
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val id = intent.data?.schemeSpecificPart
                when (intent.data?.scheme) {
                    REMIND -> {
                        app.reminders.remind(id!!)
                        app.widget.redraw() // It now says "Ready to open".
                    }
                    MARK -> app.reminders.mark(id!!)
                    else -> app.reminders.planAgain()
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Marks a capsule's claims when the alarm could not. Opening the capsule does it too, so it may give up. */
class MarkWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val isDone = (applicationContext as ThesisCapsuleApp).reminders.markClaims(inputData.getString(ID)!!)
        return if (isDone) Result.success() else if (runAttemptCount < 5) Result.retry() else Result.failure()
    }
}

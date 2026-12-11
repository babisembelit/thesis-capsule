package com.thesis_capsule.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.thesis_capsule.ThesisCapsuleApp
import com.thesis_capsule.server.ServerException
import java.util.concurrent.TimeUnit

/** Updates the widget in the background. Android decides the exact moment, and may be late. */
class WidgetWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        (applicationContext as ThesisCapsuleApp).widget.refresh()
        Result.success()
    } catch (e: ServerException) {
        // The widget keeps the old price and shows when it is from.
        if (runAttemptCount < 2) Result.retry() else Result.failure()
    }

    companion object {
        private const val REGULAR = "widget"
        private const val NOW = "widget-now"
        private val online = Constraints(requiredNetworkType = NetworkType.CONNECTED)

        /** Every 2 hours, so that one widget uses about 12 of our CoinGecko calls a day. */
        fun start(context: Context) {
            val work = PeriodicWorkRequestBuilder<WidgetWorker>(2, TimeUnit.HOURS).setConstraints(online).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(REGULAR, ExistingPeriodicWorkPolicy.KEEP, work)
        }

        fun refreshNow(context: Context) {
            val work = OneTimeWorkRequestBuilder<WidgetWorker>().setConstraints(online).build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, work)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(REGULAR)
            WorkManager.getInstance(context).cancelUniqueWork(NOW)
        }
    }
}

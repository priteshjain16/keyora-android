package com.vault.app

import android.content.Context
import androidx.work.*
import java.util.Calendar
import java.util.concurrent.TimeUnit

// first = the next time this clock time comes round; otherwise "days" after today
fun scheduleBackup(context: Context, days: Int, minuteOfDay: Int, first: Boolean) {
    val next = Calendar.getInstance().apply {
        if (!first) add(Calendar.DAY_OF_YEAR, days)
        set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
        set(Calendar.MINUTE, minuteOfDay % 60)
        set(Calendar.SECOND, 0)
        if (first && timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
    }
    val request = OneTimeWorkRequestBuilder<BackupWorker>()
        .setInitialDelay(next.timeInMillis - System.currentTimeMillis(), TimeUnit.MILLISECONDS).build()
    WorkManager.getInstance(context).enqueueUniqueWork("backup",
        if (first) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE, request)
}

fun cancelBackup(context: Context) { WorkManager.getInstance(context).cancelUniqueWork("backup") }

class BackupWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val ui = applicationContext.getSharedPreferences("ui", 0)
        if (!ui.getBoolean("auto", false)) return Result.success()
        val saved = runCatching { Vault(applicationContext).publishSnapshot(applicationContext) }.getOrDefault(false)
        if (saved) ui.edit().putLong("autoLast", System.currentTimeMillis()).apply()
        scheduleBackup(applicationContext, ui.getInt("autoDays", 7), ui.getInt("autoTime", 21 * 60), false)
        return Result.success()
    }
}

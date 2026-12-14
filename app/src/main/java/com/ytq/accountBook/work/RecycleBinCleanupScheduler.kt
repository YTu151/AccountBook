package com.ytq.accountBook.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object RecycleBinCleanupScheduler {

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<RecycleBinCleanupWorker>(
            1, TimeUnit.DAYS
        )
            .setInitialDelay(1, TimeUnit.HOURS)   // 别和冷启动抢资源
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            RecycleBinCleanupWorker.UNIQUE_NAME,
            // KEEP = 已经排过就不再排。换成 REPLACE 的话每次启动都会重置周期，
            // 一个每天都打开的 App 会让这个任务永远等不到执行。
            // 这是 WorkManager 最典型的坑，别改。
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}

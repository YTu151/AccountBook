package com.ytq.accountBook.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ytq.accountBook.AccountBookApplication

/**
 * 回收站 30 天自动清除（技术方案 8.9.1）。
 *
 * 为什么不只用 Worker：周期任务**不保证准时**，Doze 和国产 ROM 的省电策略
 * 能让「每天一次」变成「三天一次」。所以 App 启动时也立刻跑一次，两者配合。
 *
 * 也别用 Handler.postDelayed / AlarmManager：前者进程一死就没了，
 * 后者在 Doze 下同样被推迟，还更费电。30 天一次的事，WorkManager 正合适。
 */
class RecycleBinCleanupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AccountBookApplication
            ?: return Result.success()

        return try {
            val removed = app.repository.purgeExpiredRecycleBin()
            // 只在真的删了东西时留日志，平时不刷屏
            if (removed > 0) android.util.Log.i(TAG, "回收站自动清除 $removed 条")
            Result.success()
        } catch (t: Throwable) {
            // 数据库被占用之类的临时失败，退避重试；
            // 连试 3 次还不行就放弃 —— 下次启动还有兜底，不会漏
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val TAG = "RecycleBinCleanup"

        /** 唯一任务名。同一个名字只能有一个任务在排队 */
        const val UNIQUE_NAME = "recycle_bin_cleanup"

        /** 保留天数，只改这一处 */
        const val RETENTION_DAYS = 30L
    }
}

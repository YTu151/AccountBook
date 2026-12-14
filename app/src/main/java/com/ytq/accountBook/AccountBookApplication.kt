package com.ytq.accountBook

import android.app.Application
import com.ytq.accountBook.data.AccountRepository
import com.ytq.accountBook.data.AppDatabase
import com.ytq.accountBook.work.RecycleBinCleanupScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 放 Application 而不是 Activity：Activity 旋转屏幕会被销毁重建，Application 只创建一次。
 *
 * 记得在 AndroidManifest 里注册 android:name=".AccountBookApplication"，
 * 漏了这行数据库永远是空的，而且不报错 —— 最常见的翻车点。
 */
class AccountBookApplication : Application() {

    /** 全局作用域：App 存活期间一直活着，用来做不阻塞界面的初始化 */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase by lazy { AppDatabase.get(this) }

    val repository: AccountRepository by lazy { AccountRepository(database) }

    override fun onCreate() {
        super.onCreate()
        // 首次启动写入 22 个预设分类。异步跑，不卡启动。
        appScope.launch {
            repository.ensurePresetCategories()
        }

        // 回收站清理：先排后台周期任务，再立刻补跑一次。
        // 周期任务不保证准时（Doze / 国产 ROM），启动这次是「必然会跑」的那一次。
        RecycleBinCleanupScheduler.schedule(this)
        appScope.launch {
            runCatching { repository.purgeExpiredRecycleBin() }
        }
    }
}

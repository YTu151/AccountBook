package com.ytq.accountBook.ui.recycle

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.entity.BillRecord
import com.ytq.accountBook.data.entity.Category
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RecycleUiState(
    val records: List<BillRecord> = emptyList(),
    val categories: List<Category> = emptyList(),
    /** 最近一次自动清理的时间（毫秒）。null = 从没跑过，界面就不提这件事 */
    val lastCleanupAt: Long? = null
) {
    val count: Int get() = records.size
    val categoryById: Map<Long, Category> get() = categories.associateBy { it.id }

    /** 估算占用。一条记录约 200 字节，这个数字只是让你安心，不必精确 */
    val approxKb: Int get() = maxOf(if (count == 0) 0 else 1, count * 200 / 1024)
}

class RecycleBinViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository

    private val _lastCleanupAt = MutableStateFlow<Long?>(null)

    init {
        // app_setting 不是 Flow，读一次就够：清理只会在启动时和每天的后台任务里发生，
        // 这一页停留期间不会变
        viewModelScope.launch {
            _lastCleanupAt.value = runCatching { repo.lastRecycleCleanupAt() }.getOrNull()
        }
    }

    val uiState: StateFlow<RecycleUiState> = combine(
        repo.observeRecycleBin(),
        repo.observeCategories(),
        _lastCleanupAt
    ) { records, categories, lastCleanupAt ->
        RecycleUiState(records, categories, lastCleanupAt)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RecycleUiState()
    )

    /** 恢复：清 deletedAt，记录回到它原本的日期，统计也跟着回来 */
    fun restore(id: Long) = viewModelScope.launch { repo.restoreRecord(id) }

    /** 彻底删除单条。真 DELETE，不可恢复 */
    fun purge(id: Long) = viewModelScope.launch { repo.purgeRecord(id) }

    fun purgeAll() = viewModelScope.launch { repo.purgeAllRecycleBin() }
}

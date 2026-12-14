package com.ytq.accountBook.ui.category

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.entity.Category
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 一行：分类本身 + 它被用在几笔流水上（决定能不能删） */
data class CategoryRow(
    val category: Category,
    val recordCount: Int
) {
    val canDelete: Boolean get() = recordCount == 0
}

data class CategoryManageUiState(
    val active: List<CategoryRow> = emptyList(),
    val archived: List<CategoryRow> = emptyList(),
    val loading: Boolean = true,
    /** 一次性提示（删除被拒、已移动到底…）。显示完调 [CategoryManageViewModel.clearToast] */
    val toast: String? = null
)

/**
 * 分类管理。
 *
 * 有一条规矩贯穿整页：**已用过的分类不能删，只能停用**。
 * 删掉它意味着几百笔流水指向一个不存在的分类 —— 外键会拦（RESTRICT），
 * 就算绕过外键，统计里的「餐饮」也会变成一个查不到名字的空洞。
 */
class CategoryManageViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository
    private val _toast = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val data: StateFlow<List<CategoryRow>> = repo.observeAllCategories()
        .mapLatest { list ->
            // 每个分类的流水条数一次查全，避免 N 次查询之间数字打架
            val usage = repo.categoryUsage()
            list.map { CategoryRow(it, usage[it.id] ?: 0) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<CategoryManageUiState> = combine(data, _toast) { rows, toast ->
        CategoryManageUiState(
            active = rows.filter { !it.category.isArchived },
            archived = rows.filter { it.category.isArchived },
            loading = false,
            toast = toast
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        CategoryManageUiState()
    )

    fun add(name: String, emoji: String, onDone: (Boolean) -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            onDone(false)
            return
        }
        viewModelScope.launch {
            val clash = data.value.any { it.category.name == trimmed }
            if (clash) {
                _toast.value = "已经有叫「$trimmed」的分类了"
                onDone(false)
                return@launch
            }
            repo.addCategory(trimmed, emoji)
            onDone(true)
        }
    }

    fun update(id: Long, name: String, emoji: String) = viewModelScope.launch {
        repo.updateCategoryInfo(id, name, emoji)
    }

    fun setEnabled(id: Long, enabled: Boolean) = viewModelScope.launch {
        repo.setCategoryEnabled(id, enabled)
    }

    fun delete(row: CategoryRow) = viewModelScope.launch {
        if (!row.canDelete) {
            _toast.value = "「${row.category.name}」下有 ${row.recordCount} 笔流水，只能停用"
            return@launch
        }
        if (repo.deleteCategory(row.category.id)) {
            _toast.value = "已删除「${row.category.name}」"
        } else {
            _toast.value = "删除失败：这个分类下还有流水"
        }
    }

    fun move(id: Long, delta: Int) = viewModelScope.launch {
        repo.moveCategory(id, delta)
    }

    fun clearToast() {
        _toast.value = null
    }
}

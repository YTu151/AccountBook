package com.ytq.accountBook.ui.records

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.entity.Category
import com.ytq.accountBook.data.query.QueryResult
import com.ytq.accountBook.ui.util.Dates
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

data class RecordsUiState(
    val month: YearMonth = YearMonth.now(),
    val monthLabel: String = "",
    val result: QueryResult = QueryResult.EMPTY,
    val categories: List<Category> = emptyList(),
    val filter: FilterState = FilterState(),
    /** 条件回显：「12月 · 餐饮 · 合计」 */
    val specLabel: String = "",
    val pendingCount: Int = 0,
    val loading: Boolean = true
) {
    /** 分类 id → 分类，行渲染时用 */
    val categoryById: Map<Long, Category> get() = categories.associateBy { it.id }
}

class RecordsViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository

    private val _month = MutableStateFlow(YearMonth.now())
    private val _filter = MutableStateFlow(FilterState())

    init {
        // 统计页点了某个分类 → 这里换月份、换上只针对该分类的筛选条件。
        // 其它条件（关键词、金额区间）一律清掉：用户的意图是「看这个分类」，
        // 残留一个「≥¥100」会让列表莫名其妙地少掉几笔
        viewModelScope.launch {
            RecordsIntentBus.intents.collect { intent ->
                _month.value = intent.month
                _filter.value = FilterState(
                    categoryIds = intent.categoryId?.let { setOf(it) } ?: emptySet(),
                    unclassifiedOnly = intent.unclassifiedOnly,
                    // 周/年统计钻取带的区间。toSpec 里 custom > 顶栏月份，
                    // 带着它时顶栏月份只作展示，查询以区间为准
                    customFrom = intent.customFrom,
                    customTo = intent.customTo
                )
            }
        }
    }

    private data class Inputs(
        val month: YearMonth,
        val filter: FilterState,
        val categories: List<Category>,
        val pending: Int
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<RecordsUiState> = combine(
        _month,
        _filter,
        repo.observeCategories(),
        repo.observeNeedsReviewCount()
    ) { month, filter, categories, pending ->
        Inputs(month, filter, categories, pending)
    }.mapLatest { input ->
        // 一次查询同时供概览卡、日小计、分类排行使用。
        // 三处数字来自同一个 QueryResult，「排行之和 = 总额」才会天然成立。
        val spec = input.filter.toSpec(input.month)
        val result = repo.executeQuery(spec)
        val selectedNames = input.categories
            .filter { it.id in input.filter.categoryIds }
            .map { it.name }
        RecordsUiState(
            month = input.month,
            monthLabel = Dates.yearMonth(input.month.year, input.month.monthValue),
            result = result,
            categories = input.categories,
            filter = input.filter,
            specLabel = spec.describe(selectedNames),
            pendingCount = input.pending,
            loading = false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RecordsUiState()
    )

    fun prevMonth() {
        _month.value = _month.value.minusMonths(1)
        clearCustomRange()
    }

    fun nextMonth() {
        _month.value = _month.value.plusMonths(1)
        // 不限制上限，落到未来月份会显示空态，比「按钮突然点不动」更好理解
        clearCustomRange()
    }

    fun backToThisMonth() {
        _month.value = YearMonth.now()
        clearCustomRange()
    }

    /**
     * 顶栏翻月意味着「我要按月份看」，那筛选里的自定义范围就该让位，
     * 否则用户翻月没反应（条件行还写着旧范围），以为按钮坏了
     */
    private fun clearCustomRange() {
        if (_filter.value.customFrom != null || _filter.value.customTo != null) {
            _filter.value = _filter.value.copy(customFrom = null, customTo = null)
        }
    }

    fun applyFilter(filter: FilterState) {
        _filter.value = filter
    }

    fun clearFilter() {
        _filter.value = FilterState()
    }

    fun delete(id: Long) = viewModelScope.launch { repo.deleteRecord(id) }

    fun restore(id: Long) = viewModelScope.launch { repo.restoreRecord(id) }
}

package com.ytq.accountBook.ui.pending

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.MerchantNormalizer
import com.ytq.accountBook.data.entity.BillRecord
import com.ytq.accountBook.data.entity.Category
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PendingRow(
    val record: BillRecord,
    val merchantLabel: String
)

/**
 * 「名字看不出什么，但 AI 猜了一个」的一批。
 *
 * 按建议分类分组：20 笔财付通里 15 笔都被猜成餐饮，就给你一个
 * 「全部记为餐饮（15 笔）」的按钮 —— 点一次处理一批，
 * 而不是让你逐个点十五下然后放弃。
 */
data class VagueGroup(
    val categoryId: Long,
    val categoryName: String,
    val rows: List<PendingRow>
)

data class PendingUiState(
    val loading: Boolean = true,
    val categories: List<Category> = emptyList(),
    /** 商户名有信息量、但证据不够 —— 必须你亲手定 */
    val needsYou: List<PendingRow> = emptyList(),
    /** 商户名没信息量（财付通/商户1234），AI 从备注里猜出来的 */
    val vague: List<VagueGroup> = emptyList(),
    val toast: String? = null,
    /** 行内选分类后的范围提议：同商户还有别的记录，问要不要一起改（null = 不弹） */
    val scopeProposal: ScopeProposal? = null
) {
    val total: Int get() = needsYou.size + vague.sumOf { it.rows.size }
    val categoryById: Map<Long, Category> get() = categories.associateBy { it.id }
}

/**
 * 范围提议：「需要你判断」的行内选了分类，但同商户还有别的记录。
 * 弹窗让用户决定一起改还是只改这笔 —— 不能默默批量代劳，
 * 也不能只改一笔让用户以为其余的会跟着变。
 */
data class ScopeProposal(
    val record: BillRecord,
    val categoryId: Long,
    val categoryName: String,
    val merchantLabel: String,
    val othersCount: Int
)

class PendingViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository
    private val _toast = MutableStateFlow<String?>(null)
    private val _scopeProposal = MutableStateFlow<ScopeProposal?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<PendingUiState> = combine(
        repo.observePending(500),
        repo.observeCategories(),
        _toast,
        _scopeProposal
    ) { records, categories, toast, proposal ->
        build(records, categories, toast, proposal)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PendingUiState()
    )

    private fun build(
        records: List<BillRecord>,
        categories: List<Category>,
        toast: String?,
        proposal: ScopeProposal?
    ): PendingUiState {
        val byId = categories.associateBy { it.id }

        // 判据是「名字有没有信息量」，不是「有没有建议」：
        // 财付通这种名字学不到任何东西，只能逐笔确认，但可以整组确认
        val (vagueRecords, needsYouRecords) = records.partition {
            MerchantNormalizer.rulePatternOf(it.merchant) == null && it.suggestedCategoryId != null
        }

        val groups = vagueRecords
            .groupBy { it.suggestedCategoryId }
            .mapNotNull { (catId, rows) ->
                val cat = catId?.let { byId[it] } ?: return@mapNotNull null
                VagueGroup(
                    categoryId = cat.id,
                    categoryName = cat.name,
                    rows = rows.map { PendingRow(it, labelOf(it)) }
                )
            }
            .sortedByDescending { it.rows.size }

        return PendingUiState(
            loading = false,
            categories = categories,
            needsYou = needsYouRecords.map { PendingRow(it, labelOf(it)) },
            vague = groups,
            toast = toast,
            scopeProposal = proposal
        )
    }

    private fun labelOf(r: BillRecord): String =
        r.merchant.ifBlank { r.note.ifBlank { "没有商户信息" } }.take(24)

    fun confirm(record: BillRecord, categoryId: Long) {
        viewModelScope.launch {
            val learned = repo.confirmPending(
                id = record.id,
                categoryId = categoryId,
                merchant = record.merchant
            )
            _toast.value = when {
                learned != null -> "已记住：$learned → ${state.value.categoryById[categoryId]?.name}"
                record.merchant.isBlank() -> "已归类"
                // 通道名、纯编号：学不了，要如实说，不能假装记住了
                else -> "已归类。这个商户名本身没信息量，下次还会问你"
            }
        }
    }

    /**
     * 「需要你判断」行内选分类的入口。
     * 同商户还有别的记录时先弹范围提议，没有就直接确认 —— 不多问废话。
     */
    fun pick(record: BillRecord, categoryId: Long) {
        viewModelScope.launch {
            val catName = state.value.categoryById[categoryId]?.name ?: return@launch
            val others = repo.countOtherSameMerchant(record.merchant, record.id)
            if (others > 0) {
                _scopeProposal.value = ScopeProposal(
                    record = record,
                    categoryId = categoryId,
                    categoryName = catName,
                    merchantLabel = labelOf(record),
                    othersCount = others
                )
            } else {
                confirm(record, categoryId)
            }
        }
    }

    /** 范围提议的答复。[withHistory]=true 连历史一起改（学规则 + reassignHistory） */
    fun answerScope(withHistory: Boolean) {
        val p = _scopeProposal.value ?: return
        _scopeProposal.value = null
        if (!withHistory) {
            confirm(p.record, p.categoryId)
            return
        }
        viewModelScope.launch {
            val learned = repo.confirmPending(
                id = p.record.id,
                categoryId = p.categoryId,
                merchant = p.record.merchant
            )
            val n = repo.reassignHistory(p.record.merchant, p.categoryId, p.record.id)
            _toast.value = when {
                learned != null -> "已记住：$learned → ${p.categoryName}（同商户 $n 笔一起改了）"
                else -> "已归类，同商户 $n 笔一起改了"
            }
        }
    }

    /** 点弹窗外面 = 什么都不做，回到待确认列表 */
    fun dismissScope() {
        _scopeProposal.value = null
    }

    /** 整组确认。**不学规则** —— 名字没信息量，学了会把整条通道拖下水 */
    fun confirmGroup(group: VagueGroup) {
        viewModelScope.launch {
            group.rows.forEach { row ->
                repo.confirmPending(
                    id = row.record.id,
                    categoryId = group.categoryId,
                    merchant = row.record.merchant,
                    learn = false
                )
            }
            _toast.value = "${group.rows.size} 笔记为${group.categoryName}"
        }
    }

    /** 「就这样，别再问」：不选分类、不删记录，只是不再提醒 */
    fun dismiss(record: BillRecord) {
        viewModelScope.launch {
            repo.dismissPending(record.id)
            _toast.value = "不再问这一笔。它仍会算在「未分类」里"
        }
    }

    fun dismissAll() {
        viewModelScope.launch {
            val n = repo.dismissAllPending()
            _toast.value = if (n == 0) "没有待确认的了" else "$n 笔都标成「不再问」，仍算未分类"
        }
    }

    fun clearToast() {
        _toast.value = null
    }
}

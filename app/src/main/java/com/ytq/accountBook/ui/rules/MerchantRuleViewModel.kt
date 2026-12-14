package com.ytq.accountBook.ui.rules

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.entity.Category
import com.ytq.accountBook.data.entity.MerchantRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RuleRow(
    val rule: MerchantRule,
    val categoryName: String,
    val emoji: String,
    val manual: Boolean
)

data class RuleUiState(
    val loading: Boolean = true,
    val rows: List<RuleRow> = emptyList(),
    val categories: List<Category> = emptyList(),
    val toast: String? = null
) {
    /** 有几条规则是「够硬」的：≥2 票且领先 ≥2。只有这些会静默归类 */
    val strongCount: Int get() = rows.count { it.rule.voteCount >= 2 }
}

class MerchantRuleViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository
    private val _toast = MutableStateFlow<String?>(null)

    val state: StateFlow<RuleUiState> = combine(
        repo.observeRules(),
        repo.observeCategories(),
        _toast
    ) { rules, categories, toast ->
        val byId = categories.associateBy { it.id }
        RuleUiState(
            loading = false,
            rows = rules.map { r ->
                RuleRow(
                    rule = r,
                    categoryName = byId[r.categoryId]?.name ?: "已删除的分类",
                    emoji = byId[r.categoryId]?.emoji ?: "❓",
                    manual = r.source == "MANUAL_FIX"
                )
            },
            categories = categories,
            toast = toast
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RuleUiState()
    )

    fun changeCategory(rule: MerchantRule, categoryId: Long) {
        viewModelScope.launch {
            repo.updateRuleCategory(rule.id, categoryId)
            val name = state.value.categories.firstOrNull { it.id == categoryId }?.name ?: "新分类"
            _toast.value = "「${rule.pattern}」以后判 ${name}"
        }
    }

    fun delete(rule: MerchantRule) {
        viewModelScope.launch {
            val name = state.value.rows.firstOrNull { it.rule.id == rule.id }?.categoryName ?: "该分类"
            repo.deleteRule(rule.id)
            _toast.value = "已删掉「${rule.pattern} → $name」这条规则"
        }
    }

    fun recompute() {
        viewModelScope.launch {
            _toast.value = "正在按规则重算…"
            val n = repo.recomputeFromRules()
            _toast.value = if (n == 0) {
                "重算完了，没有需要改的记录"
            } else {
                "重算了历史，改了 $n 笔"
            }
        }
    }

    fun clearToast() {
        _toast.value = null
    }
}

package com.ytq.accountBook.ui.edit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.MerchantNormalizer
import com.ytq.accountBook.data.RecordSource
import com.ytq.accountBook.data.entity.BillRecord
import com.ytq.accountBook.data.entity.Category
import com.ytq.accountBook.data.query.QueryEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 改分类时「改到多大范围」（技术方案 6.6） */
enum class FixScope(val label: String) {
    ONLY_THIS("只改这一笔"),
    REMEMBER("改这一笔，并记住这个商户"),
    ALL_HISTORY("改这一笔，并改所有同商户历史")
}

/** 保存前的两道确认：先问范围，再看变更摘要 */
enum class ConfirmPhase { NONE, RANGE, SUMMARY }

data class EditState(
    val isNew: Boolean = true,
    val loading: Boolean = true,
    val amountInput: String = "",
    val categoryId: Long? = null,
    val note: String = "",
    val occurredAt: Long = System.currentTimeMillis(),
    val merchant: String = "",
    val categories: List<Category> = emptyList(),
    val original: BillRecord? = null,
    val fixScope: FixScope = FixScope.REMEMBER,
    val confirmPhase: ConfirmPhase = ConfirmPhase.NONE,
    val saved: Boolean = false,
    val toast: String? = null,
    /**
     * 原记录是负数（退款）。输入框里只放绝对值 ——
     * 数字键盘没有负号键，放 "-300.00" 进去，解析就会失败，
     * 保存按钮永远灰着，你连改个备注都改不了。符号靠这个标记补回去。
     *
     * P6 起新建也能切换：平台返利、返现这类「钱回来了」都走它，
     * 落库负数冲减本月支出（技术方案 ②：退款 = 负数记录，不引入新字段）。
     */
    val negative: Boolean = false
) {
    /** 绝对值，用于「能不能保存」判断 */
    val cents: Long? get() = QueryEngine.parseYuanToCents(amountInput)

    /** 真正写库的金额：负数记录带上负号 */
    val signedCents: Long? get() = cents?.let { if (negative) -it else it }

    /** 金额必须是正数且选了分类 —— 服务端没校验，这里就是唯一一道门 */
    val canSave: Boolean get() = (cents ?: 0) > 0 && categoryId != null

    val selectedCategory: Category? get() = categories.firstOrNull { it.id == categoryId }
}

class RecordEditViewModel(
    app: Application,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository
    private val recordId: Long = savedStateHandle.get<Long>("recordId") ?: 0L

    /**
     * 「复制一笔」带进来的原记录 id。和 [recordId] 二选一：
     * - recordId > 0 → 改这笔
     * - fromId > 0   → 抄它的金额/分类/备注，但**当成新增**写一条
     */
    private val copyFromId: Long = savedStateHandle.get<Long>("fromId") ?: 0L

    private val _state = MutableStateFlow(EditState(isNew = recordId <= 0L))
    val state: StateFlow<EditState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val categories = runCatching { repo.observeCategories().first() }.getOrDefault(emptyList())
            val source = when {
                recordId > 0L -> repo.findRecord(recordId)
                copyFromId > 0L -> repo.findRecord(copyFromId)
                else -> null
            }
            // 复制时 original 必须置 null：它不是「正在改的那条」，
            // 留着会让摘要弹窗拿旧值做对比，还会让保存走进编辑分支
            val copying = recordId <= 0L && source != null
            _state.update { s ->
                s.copy(
                    loading = false,
                    categories = categories,
                    amountInput = source?.let { QueryEngine.plainYuan(abs(it.amountCents)) } ?: "",
                    categoryId = source?.categoryId,
                    note = source?.note ?: "",
                    // 复制的意义是「今天又花了同样的钱」，日期用现在，不抄旧的
                    occurredAt = if (copying) s.occurredAt else source?.occurredAt ?: s.occurredAt,
                    merchant = source?.merchant ?: "",
                    // 复制一笔永远是支出：抄的是「花了多少钱」，不是「退回来多少钱」
                    negative = !copying && (source?.amountCents ?: 0L) < 0L,
                    original = if (copying) null else source
                )
            }
        }
    }

    /**
     * 切「支出/收入」。收入落库负数冲减支出（技术方案 ②），
     * 金额不变只翻符号——输入框里始终是绝对值。
     */
    fun setIncome(income: Boolean) = _state.update { it.copy(negative = income) }

    fun inputDigit(d: Char) = _state.update { s ->
        val cur = s.amountInput
        val next = when {
            cur.isEmpty() -> if (d == '0') "0" else d.toString()
            cur == "0" -> d.toString()               // 避免出现 "05"
            cur.contains('.') -> {
                val decimals = cur.substringAfter('.')
                if (decimals.length >= 2) cur else cur + d
            }
            cur.length >= 7 -> cur                    // 整数位封顶 7 位，够记到千万
            else -> cur + d
        }
        s.copy(amountInput = next)
    }

    fun inputDot() = _state.update { s ->
        if (s.amountInput.contains('.')) s
        else s.copy(amountInput = if (s.amountInput.isEmpty()) "0." else s.amountInput + ".")
    }

    fun backspace() = _state.update { s ->
        s.copy(amountInput = s.amountInput.dropLast(1))
    }

    fun clearAmount() = _state.update { it.copy(amountInput = "") }

    fun selectCategory(id: Long) = _state.update { it.copy(categoryId = id) }

    fun setNote(text: String) = _state.update { it.copy(note = text.take(100)) }

    /** 商户名。手动记的账填了它，明细第一行就显示它，也才学得进规则表 */
    fun setMerchant(text: String) = _state.update { it.copy(merchant = text.take(30)) }

    fun setDate(millis: Long) = _state.update { it.copy(occurredAt = millis) }

    fun chooseScope(scope: FixScope) = _state.update {
        it.copy(fixScope = scope, confirmPhase = ConfirmPhase.SUMMARY)
    }

    fun dismissConfirm() = _state.update { it.copy(confirmPhase = ConfirmPhase.NONE) }

    /**
     * 点保存。
     * - 新增：直接写库
     * - 编辑：一个字段都没改就直接返回，**不弹任何东西**（点进去看一眼不算修改）
     */
    fun save() {
        val s = _state.value
        val cents = s.signedCents ?: return
        val categoryId = s.categoryId ?: return

        if (s.isNew) {
            viewModelScope.launch {
                repo.addRecord(
                    BillRecord(
                        amountCents = cents,
                        categoryId = categoryId,
                        merchant = s.merchant.trim(),
                        note = s.note.trim(),
                        occurredAt = s.occurredAt,
                        source = RecordSource.MANUAL
                    )
                )
                _state.update { it.copy(saved = true) }
            }
            return
        }

        val original = s.original ?: return
        val categoryChanged = categoryId != original.categoryId
        val merchantChanged = s.merchant.trim() != original.merchant
        val anythingChanged = cents != original.amountCents ||
            categoryChanged ||
            merchantChanged ||
            s.note.trim() != original.note ||
            s.occurredAt != original.occurredAt

        if (!anythingChanged) {
            _state.update { it.copy(saved = true) }
            return
        }

        // 分类变了、且这个商户名有信息量 → 先问范围，再给摘要。
        // 顺序不能反：范围决定了「这条规则要不要建」，摘要只是核对数字。
        // 商户以输入框为准——手填的名字也照样能学
        if (categoryChanged && MerchantNormalizer.rulePatternOf(s.merchant.ifBlank { original.merchant }.trim()) != null) {
            _state.update { it.copy(confirmPhase = ConfirmPhase.RANGE) }
        } else {
            _state.update { it.copy(confirmPhase = ConfirmPhase.SUMMARY) }
        }
    }

    /** 摘要页点「确认保存」 */
    fun commit() {
        val s = _state.value
        val original = s.original ?: return
        val cents = s.signedCents ?: return
        val categoryId = s.categoryId ?: return

        viewModelScope.launch {
            val newMerchant = s.merchant.ifBlank { original.merchant }.trim()
            repo.updateRecord(original.id, cents, categoryId, s.note.trim(), s.occurredAt, newMerchant)

            // 只有「有商户名」的记录才可能学到东西。手记的记录没填商户时
            // 不写规则也不提示「学不到」——那句话对手记是误导
            val canLearn = newMerchant.isNotEmpty()

            var learnedPattern: String? = null
            var historyChanged = 0
            if (categoryId != original.categoryId && canLearn) {
                when (s.fixScope) {
                    FixScope.ONLY_THIS -> Unit
                    FixScope.REMEMBER -> {
                        learnedPattern = repo.learnRule(newMerchant, categoryId)
                    }
                    FixScope.ALL_HISTORY -> {
                        learnedPattern = repo.learnRule(newMerchant, categoryId)
                        historyChanged = repo.reassignHistory(newMerchant, categoryId, original.id)
                    }
                }
            }

            val catName = s.categories.firstOrNull { it.id == categoryId }?.name ?: ""
            // 这条 toast 不是装饰：没有它，你不知道系统到底学没学，下次还是会不放心地盯一眼
            val toast = when {
                categoryId == original.categoryId -> null
                !canLearn -> null
                s.fixScope == FixScope.ONLY_THIS -> null
                learnedPattern == null -> "这个商户名里没有可用的信息，下次还得你确认"
                historyChanged > 0 -> "已记住：$learnedPattern → $catName（已改 $historyChanged 笔）"
                else -> "已记住：$learnedPattern → $catName"
            }
            _state.update { it.copy(saved = true, toast = toast) }
        }
    }
}

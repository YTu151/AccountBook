package com.ytq.accountBook.ui.edit

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ytq.accountBook.data.entity.Category
import com.ytq.accountBook.data.query.QueryEngine
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.BrandBlueLight
import com.ytq.accountBook.ui.theme.CardBg
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.theme.PageBg
import com.ytq.accountBook.ui.theme.RefundGreen
import com.ytq.accountBook.ui.util.Dates
import java.time.LocalDate

/**
 * 记一笔 / 改一笔，同一个页面。
 *
 * 为什么合一：两个场景 90% 的字段和交互是一样的，拆成两页会出现
 * 「新增能记但现在改不了」这种漂移。差异只有三处：
 * 标题、保存前是否弹确认、以及改分类时的范围三选项。
 *
 * 手记是兜底路径（主路径是自动抓通知），所以这一页刻意做得轻：
 * 金额 → 分类 → 备注，三步就能退出，不做必填校验之外的任何拦截。
 */
@Composable
fun RecordEditScreen(
    onDone: () -> Unit,
    viewModel: RecordEditViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(state.saved) {
        if (state.saved) {
            state.toast?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            onDone()
        }
    }

    val openDatePicker = {
        val d = Dates.toLocalDate(state.occurredAt)
        DatePickerDialog(
            context,
            { _, y, m, day ->
                viewModel.setDate(Dates.fromLocalDate(LocalDate.of(y, m + 1, day)))
            },
            d.year,
            d.monthValue - 1,
            d.dayOfMonth
        ).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
    ) {
        // ── 顶栏 ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "取消",
                fontSize = 14.sp,
                color = InkMedium,
                modifier = Modifier
                    .width(52.dp)
                    .clickable(onClick = onDone)
                    .padding(vertical = 6.dp)
            )
            Text(
                text = if (state.isNew) "记一笔" else "修改",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = InkStrong,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "保存",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (state.canSave) BrandBlue else InkWeak,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .width(52.dp)
                    .clickable(enabled = state.canSave) { viewModel.save() }
                    .padding(vertical = 6.dp)
            )
        }

        // ── 支出 / 收入 ──
        // 收入 = 退款、平台返现、红包奖励这类「钱回来了」：落库负数，
        // 本月支出自动扣减。编辑已有的负数记录时「收入」自动选中，语义一致
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KindButton(
                label = "支出",
                active = !state.negative,
                activeColor = ExpenseRed,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.setIncome(false) }
            )
            KindButton(
                label = "收入",
                active = state.negative,
                activeColor = RefundGreen,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.setIncome(true) }
            )
        }
        if (state.negative) {
            Text(
                text = "这笔钱是回来的（退款、平台返现），会从本月支出里扣掉",
                fontSize = 11.sp,
                color = InkWeak,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }

        // ── 金额 ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            // 负数记录（退款/返利）：输入框里是绝对值，负号单独画在 ¥ 前面。
            // 不画的话，你改一笔退款会把「-300」存成「+300」，统计悄悄多出 600。
            // 绿色和明细列表里负数金额一致——看到就知道这是钱回来了
            if (state.negative) {
                Text(
                    text = "-",
                    fontSize = 22.sp,
                    color = RefundGreen,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            Text(text = "¥", fontSize = 22.sp, color = InkMedium, modifier = Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = state.amountInput.ifEmpty { "0" },
                fontSize = 38.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (state.amountInput.isEmpty()) InkWeak else InkStrong
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = state.selectedCategory?.let { "${it.emoji} ${it.name}" } ?: "选个分类",
                fontSize = 13.sp,
                color = if (state.selectedCategory == null) InkWeak else BrandBlue
            )
        }

        // ── 日期 + 备注 ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = Dates.dateButton(state.occurredAt) + " ›",
                fontSize = 12.sp,
                color = BrandBlue,
                modifier = Modifier
                    .clickable(onClick = openDatePicker)
                    .padding(vertical = 6.dp)
            )
        }

        // ── 商户 + 备注 ──
        // 商户是第一显示位（明细第一行就是它），还决定这笔账能不能学进规则表；
        // 备注是补充。两个都可选，但手记的账填一个商户，自动记账的价值就开始滚雪球
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            OutlinedTextField(
                value = state.merchant,
                onValueChange = viewModel::setMerchant,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text(
                        text = "商户，如 星巴克（选填）",
                        fontSize = 13.sp,
                        color = InkWeak
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BrandBlue,
                    unfocusedBorderColor = Color(0xFFE3E6EB),
                    focusedContainerColor = CardBg,
                    unfocusedContainerColor = CardBg
                )
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = state.note,
                onValueChange = viewModel::setNote,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                // placeholder 跟着分类变（技术方案 8.5）：消费类问「买了什么」，
                // 转账类问「这笔钱用在什么」。写在框里的例子比说明书管用
                placeholder = {
                    Text(
                        text = notePlaceholder(state.selectedCategory?.name),
                        fontSize = 13.sp,
                        color = InkWeak
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BrandBlue,
                    unfocusedBorderColor = Color(0xFFE3E6EB),
                    focusedContainerColor = CardBg,
                    unfocusedContainerColor = CardBg
                )
            )
        }

        // ── 分类宫格：常用 4 个钉在顶部，其余按固定顺序 ──
        CategoryGrid(
            categories = state.categories,
            selectedId = state.categoryId,
            modifier = Modifier.weight(1f),
            onSelect = viewModel::selectCategory
        )

        // ── 金额键盘 ──
        AmountKeypad(
            onDigit = viewModel::inputDigit,
            onDot = viewModel::inputDot,
            onBackspace = viewModel::backspace,
            onClear = viewModel::clearAmount
        )
    }

    if (state.confirmPhase == ConfirmPhase.RANGE) {
        RangeDialog(
            merchant = state.original?.merchant ?: "",
            selected = state.fixScope,
            onSelect = viewModel::chooseScope,
            onDismiss = viewModel::dismissConfirm
        )
    }

    if (state.confirmPhase == ConfirmPhase.SUMMARY) {
        SummaryDialog(state = state, onConfirm = viewModel::commit, onDismiss = viewModel::dismissConfirm)
    }
}

private fun notePlaceholder(categoryName: String?): String = when (categoryName) {
    null -> "可选，写点能帮你回忆的"
    "转账", "亲属卡", "还款", "发红包", "退还", "其他人情" -> "这笔钱用在什么？"
    "其他" -> "可选，写点能帮你回忆的"
    else -> "买了什么？"
}

/**
 * 「支出 / 收入」分段按钮。选中态用各自的颜色整块填充——
 * 支出红、收入绿，跟明细里金额的颜色约定一致，选错一眼就能看出来。
 */
@Composable
private fun KindButton(
    label: String,
    active: Boolean,
    activeColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Text(
        text = label,
        fontSize = 14.sp,
        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
        color = if (active) androidx.compose.ui.graphics.Color.White else InkWeak,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) activeColor else activeColor.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
    )
}

@Composable
private fun CategoryGrid(
    categories: List<Category>,
    selectedId: Long?,
    modifier: Modifier = Modifier,
    onSelect: (Long) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(categories, key = { it.id }) { c ->
            val selected = c.id == selectedId
            val shape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .height(58.dp)
                    .clip(shape)
                    .background(if (selected) BrandBlueLight else CardBg)
                    .border(1.dp, if (selected) BrandBlue else Color.Transparent, shape)
                    .clickable { onSelect(c.id) },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = c.emoji, fontSize = 17.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = c.name,
                        fontSize = 11.sp,
                        color = if (selected) BrandBlue else InkStrong,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AmountKeypad(
    onDigit: (Char) -> Unit,
    onDot: () -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "⌫")
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardBg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key ->
                    KeyButton(label = key, modifier = Modifier.weight(1f)) {
                        when (key) {
                            "⌫" -> onBackspace()
                            "." -> onDot()
                            else -> onDigit(key[0])
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(PageBg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = if (label.length > 1) 16.sp else 20.sp,
            color = when (label) {
                "⌫" -> InkMedium
                "C" -> ExpenseRed
                else -> InkStrong
            }
        )
    }
}

/** 范围三选项。默认高亮「记住这个商户」——改一次就能学到，是这个 App 的核心承诺 */
@Composable
private fun RangeDialog(
    merchant: String,
    selected: FixScope,
    onSelect: (FixScope) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("改分类的范围", fontSize = 16.sp, color = InkStrong) },
        text = {
            Column {
                Text(
                    text = "商户：${merchant.ifBlank { "（无商户名）" }}",
                    fontSize = 12.sp,
                    color = InkMedium
                )
                Spacer(Modifier.height(10.dp))
                FixScope.entries.forEach { scope ->
                    val active = scope == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(scope) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .border(
                                    1.2.dp,
                                    if (active) BrandBlue else InkWeak,
                                    RoundedCornerShape(7.dp)
                                )
                                .background(if (active) BrandBlue else Color.Transparent)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = scope.label,
                            fontSize = 14.sp,
                            color = if (active) BrandBlue else InkStrong
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = InkMedium) }
        }
    )
}

/**
 * 变更摘要。
 *
 * 不用「确定要保存吗」：那种框按十次有九次是闭眼点确定，它只是在拦你。
 * 摘要强制把改前改后对一眼 —— 改错金额、点错分类，就是在这里被发现的。
 */
@Composable
private fun SummaryDialog(
    state: EditState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val original = state.original
    val cents = state.signedCents
    val diffs = mutableListOf<Triple<String, String, String>>()
    if (original != null) {
        if (cents != null && cents != original.amountCents) {
            diffs += Triple(
                "金额",
                QueryEngine.signedYuanText(original.amountCents),
                QueryEngine.signedYuanText(cents)
            )
        }
        if (state.categoryId != original.categoryId) {
            val before = state.categories.firstOrNull { it.id == original.categoryId }?.name ?: "未分类"
            val after = state.selectedCategory?.name ?: "未分类"
            diffs += Triple("分类", before, after)
        }
        if (state.note.trim() != original.note) {
            diffs += Triple(
                "备注",
                original.note.ifBlank { "（空）" },
                state.note.trim().ifBlank { "（空）" }
            )
        }
        if (state.occurredAt != original.occurredAt) {
            diffs += Triple(
                "日期",
                Dates.monthDay(Dates.toLocalDate(original.occurredAt)),
                Dates.monthDay(Dates.toLocalDate(state.occurredAt))
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("保存这笔修改？", fontSize = 16.sp, color = InkStrong) },
        text = {
            Column {
                diffs.forEach { (label, before, after) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            color = InkMedium,
                            modifier = Modifier.width(40.dp)
                        )
                        Text(text = before, fontSize = 13.sp, color = InkWeak)
                        Text(text = "  →  ", fontSize = 13.sp, color = InkWeak)
                        Text(text = after, fontSize = 13.sp, color = InkStrong)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("确认保存", color = BrandBlue) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("继续修改", color = InkMedium) }
        }
    )
}

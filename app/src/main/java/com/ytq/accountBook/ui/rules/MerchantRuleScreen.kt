package com.ytq.accountBook.ui.rules

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ytq.accountBook.ui.components.AppCard
import com.ytq.accountBook.ui.components.CardDivider
import com.ytq.accountBook.ui.components.CardHeader
import com.ytq.accountBook.ui.components.EmptyHint
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.BrandBlueLight
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.theme.PageBg
import com.ytq.accountBook.ui.util.Dates

/**
 * 商户规则（P4）。
 *
 * 绝大多数记账 App 的自动归类让人不信任，是因为它是黑盒 ——
 * 错了一次你不知道为什么错，也不知道下次会不会再错。
 * 这一页就是把这个黑盒打开：每条规则几票、从哪来、什么时候用过，全部摆出来，
 * 能改、能删、能按当前规则重算历史。
 *
 * 你才敢把判断权交给它。
 */
@Composable
fun MerchantRuleScreen(
    onBack: () -> Unit,
    viewModel: MerchantRuleViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    var confirmRecompute by remember { mutableStateOf(false) }

    LaunchedEffect(state.toast) {
        state.toast?.let {
            snackbar.showSnackbar(it)
            viewModel.clearToast()
        }
    }

    Scaffold(
        containerColor = PageBg,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "‹ 返回",
                    fontSize = 14.sp,
                    color = InkMedium,
                    modifier = Modifier
                        .clickable(onClick = onBack)
                        .padding(vertical = 6.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "商户规则",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkStrong
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(52.dp))
            }

            AppCard {
                CardHeader(title = "票数怎么算")
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    RuleLine("你手动改一次", "+3 票", BrandBlue)
                    RuleLine("AI 判一次", "+1 票", InkMedium)
                    RuleLine("导入一次", "最多 +3 票（整批封顶）", InkMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "≥ 2 票、且比第二名的分类多 ≥ 2 票，才会直接归类不再问你。" +
                            "差得不够就只给建议 —— 猜错了比不猜更麻烦。",
                        fontSize = 11.sp,
                        color = InkWeak
                    )
                    if (state.rows.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "现在有 ${state.rows.size} 条规则，其中 ${state.strongCount} 条够硬。",
                            fontSize = 11.sp,
                            color = InkMedium
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            if (state.rows.isEmpty() && !state.loading) {
                AppCard {
                    EmptyHint(
                        text = "还没有规则",
                        hint = "导入账单，或者手动改几次分类，规则会自己长出来"
                    )
                }
            } else {
                AppCard {
                    CardHeader(title = "按票数排序")
                    state.rows.forEachIndexed { index, row ->
                        if (index > 0) CardDivider()
                        RuleRowView(
                            row = row,
                            categories = state.categories,
                            expanded = expandedId == row.rule.id,
                            onToggle = {
                                expandedId = if (expandedId == row.rule.id) null else row.rule.id
                            },
                            onPick = { catId -> viewModel.changeCategory(row.rule, catId) },
                            onDelete = { viewModel.delete(row.rule) }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }

                Text(
                    text = "按当前规则重算历史",
                    fontSize = 13.sp,
                    color = BrandBlue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { confirmRecompute = true }
                        .padding(vertical = 12.dp),
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "只改「够硬」的规则命中的记录，弱规则不动",
                    fontSize = 10.sp,
                    color = InkWeak,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (confirmRecompute) {
        AlertDialog(
            onDismissRequest = { confirmRecompute = false },
            title = { Text("按规则重算所有历史？", fontSize = 16.sp, color = InkStrong) },
            text = {
                Text(
                    text = "会把历史上所有符合「够硬规则」的记录改成规则里的分类。" +
                        "包括你手动改过、但规则后来又被别的记录带偏的那些。",
                    fontSize = 13.sp,
                    color = InkMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRecompute = false
                    viewModel.recompute()
                }) { Text("重算", color = BrandBlue) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRecompute = false }) {
                    Text("取消", color = InkMedium)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleRowView(
    row: RuleRow,
    categories: List<com.ytq.accountBook.data.entity.Category>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onPick: (Long) -> Unit,
    onDelete: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = row.rule.pattern, fontSize = 14.sp, color = InkStrong)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append("最近 ")
                        append(Dates.monthDay(Dates.toLocalDate(row.rule.lastUsedAt)))
                        if (row.manual) append(" · 你改的")
                    },
                    fontSize = 10.sp,
                    color = InkWeak
                )
            }
            Text(
                text = "${row.emoji} ${row.categoryName}",
                fontSize = 12.sp,
                color = InkStrong,
                modifier = Modifier
                    .background(BrandBlueLight, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${row.rule.voteCount} 票",
                fontSize = 12.sp,
                color = when {
                    row.rule.voteCount >= 2 -> BrandBlue
                    else -> InkWeak
                }
            )
        }

        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BrandBlueLight.copy(alpha = 0.35f))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(text = "改成", fontSize = 11.sp, color = InkWeak)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { c ->
                        val same = c.name == row.categoryName
                        Text(
                            text = "${c.emoji} ${c.name}",
                            fontSize = 12.sp,
                            color = if (same) BrandBlue else InkStrong,
                            modifier = Modifier
                                .background(PageBg, RoundedCornerShape(8.dp))
                                .then(
                                    if (same) Modifier.border(
                                        1.dp, BrandBlue, RoundedCornerShape(8.dp)
                                    ) else Modifier
                                )
                                .clickable(enabled = !same) { onPick(c.id) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "删掉这条规则",
                    fontSize = 12.sp,
                    color = ExpenseRed,
                    modifier = Modifier
                        .clickable(onClick = onDelete)
                        .padding(vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun RuleLine(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Text(text = label, fontSize = 12.sp, color = InkMedium, modifier = Modifier.weight(1f))
        Text(text = value, fontSize = 12.sp, color = color)
    }
}

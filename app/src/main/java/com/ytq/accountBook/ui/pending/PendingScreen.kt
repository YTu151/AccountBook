package com.ytq.accountBook.ui.pending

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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import com.ytq.accountBook.data.entity.BillRecord
import com.ytq.accountBook.data.query.QueryEngine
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
 * 待确认（P4）。
 *
 * 这一页存在的理由写出来就一句话：**不确定的账得有人问，问的方式要能一次解决多笔。**
 *
 * 分两组，不是按「有没有建议」分的，是按「商户名值不值得学」分的：
 * - 上组：名字是财付通、商户1234，学不到东西，但 AI 从备注里猜出了分类，
 *   所以允许整组确认（不写规则）
 * - 下组：名字有信息量但证据不够，必须逐笔看 —— 你这一下点下去，
 *   系统是要记住的，不能批量代劳
 */
@Composable
fun PendingScreen(
    onBack: () -> Unit,
    onOpenRecord: (Long) -> Unit,
    viewModel: PendingViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    var confirmDismissAll by remember { mutableStateOf(false) }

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
                    text = "待确认",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkStrong
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(52.dp))
            }

            if (state.total > 0) {
                Text(
                    text = "${state.total} 笔还没定分类。定完就不再问；不定就一直挂着。",
                    fontSize = 12.sp,
                    color = InkMedium,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            if (state.total == 0 && !state.loading) {
                AppCard {
                    EmptyHint(
                        text = "没有待确认的了",
                        hint = "导入或自动抓到的账，只要 AI 不确定就会出现在这里"
                    )
                }
            }

            state.vague.forEach { group ->
                VagueGroupCard(
                    group = group,
                    onConfirmAll = { viewModel.confirmGroup(group) },
                    onConfirmOne = { row -> viewModel.confirm(row.record, group.categoryId) }
                )
            }

            if (state.needsYou.isNotEmpty()) {
                AppCard {
                    CardHeader(
                        title = "需要你判断",
                        trailing = "${state.needsYou.size} 笔"
                    )
                    Text(
                        text = "这些商户名 AI 也看不出来。点一行选分类，选完就记住了。",
                        fontSize = 11.sp,
                        color = InkWeak,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                    state.needsYou.forEachIndexed { index, row ->
                        if (index > 0) CardDivider()
                        NeedsYouRow(
                            row = row,
                            categories = state.categories,
                            expanded = expandedId == row.record.id,
                            suggestedName = row.record.suggestedCategoryId
                                ?.let { state.categoryById[it]?.name },
                            onToggle = {
                                expandedId = if (expandedId == row.record.id) null else row.record.id
                            },
                            onPick = { catId -> viewModel.pick(row.record, catId) },
                            onOpen = { onOpenRecord(row.record.id) },
                            onDismiss = { viewModel.dismiss(row.record) }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }

            if (state.total > 0) {
                Text(
                    text = "全部就这么放着",
                    fontSize = 13.sp,
                    color = ExpenseRed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { confirmDismissAll = true }
                        .padding(vertical = 12.dp),
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "它们会继续算进「未分类」，只是不再提醒",
                    fontSize = 10.sp,
                    color = InkWeak,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (state.scopeProposal != null) {
        val p = state.scopeProposal
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { viewModel.dismissScope() },
            title = {
                Text(
                    "同商户还有 ${p!!.othersCount} 笔",
                    fontSize = 16.sp,
                    color = InkStrong
                )
            },
            text = {
                Text(
                    text = "「${p!!.merchantLabel}」同商户的 ${p.othersCount} 笔记录也改成" +
                        "「${p.categoryName}」吗？其中已定分类的会被覆盖。",
                    fontSize = 13.sp,
                    color = InkMedium
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = { viewModel.answerScope(true) }
                ) { Text("一起改（${p!!.othersCount + 1} 笔）", color = BrandBlue) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { viewModel.answerScope(false) }
                ) { Text("只改这一笔", color = InkMedium) }
            }
        )
    }

    if (confirmDismissAll) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDismissAll = false },
            title = { Text("不再提醒这 ${state.total} 笔？", fontSize = 16.sp, color = InkStrong) },
            text = {
                Text(
                    text = "记录不会被删，也不会被分类。统计页里它们会一直待在「未分类」那一瓣里，" +
                        "那个数字只会变大不会变小。",
                    fontSize = 13.sp,
                    color = InkMedium
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirmDismissAll = false
                    viewModel.dismissAll()
                }) { Text("就这么放着", color = ExpenseRed) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmDismissAll = false }) {
                    Text("再想想", color = InkMedium)
                }
            }
        )
    }
}

@Composable
private fun VagueGroupCard(
    group: VagueGroup,
    onConfirmAll: () -> Unit,
    onConfirmOne: (PendingRow) -> Unit
) {
    AppCard {
        CardHeader(
            title = "AI 猜是「${group.categoryName}」",
            trailing = "${group.rows.size} 笔"
        )
        Text(
            text = "这些商户名本身看不出消费类型（财付通、商户1234 这类）。" +
                "AI 是从商品和备注里猜的，猜对就整组确认 —— 但这类名字不会被记住。",
            fontSize = 11.sp,
            color = InkWeak,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
        )
        group.rows.forEachIndexed { index, row ->
            if (index > 0) CardDivider()
            PendingLine(
                row = row,
                onClick = { onConfirmOne(row) },
                trailingHint = "点一下确认"
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "全部记为「${group.categoryName}」（${group.rows.size} 笔）",
            fontSize = 13.sp,
            color = BrandBlue,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onConfirmAll)
                .padding(vertical = 10.dp),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NeedsYouRow(
    row: PendingRow,
    categories: List<com.ytq.accountBook.data.entity.Category>,
    expanded: Boolean,
    suggestedName: String?,
    onToggle: () -> Unit,
    onPick: (Long) -> Unit,
    onOpen: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.merchantLabel,
                    fontSize = 14.sp,
                    color = InkStrong
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(Dates.monthDay(Dates.toLocalDate(row.record.occurredAt)))
                        append(" ")
                        append(Dates.time(row.record.occurredAt))
                        if (row.record.note.isNotBlank()) append(" · ${row.record.note.take(18)}")
                    },
                    fontSize = 11.sp,
                    color = InkWeak
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = QueryEngine.signedYuanText(row.record.amountCents),
                    fontSize = 14.sp,
                    color = InkStrong
                )
                suggestedName?.let {
                    Spacer(Modifier.height(3.dp))
                    // 建议用虚线框、不上色：它是「AI 觉得」，不是「已定」
                    Text(
                        text = "猜是 $it",
                        fontSize = 10.sp,
                        color = InkWeak,
                        modifier = Modifier
                            .border(1.dp, InkWeak.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }

        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BrandBlueLight.copy(alpha = 0.35f))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { c ->
                        Text(
                            text = "${c.emoji} ${c.name}",
                            fontSize = 12.sp,
                            color = InkStrong,
                            modifier = Modifier
                                .background(PageBg, RoundedCornerShape(8.dp))
                                .clickable { onPick(c.id) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row {
                    Text(
                        text = "去改这一笔",
                        fontSize = 12.sp,
                        color = BrandBlue,
                        modifier = Modifier
                            .clickable(onClick = onOpen)
                            .padding(vertical = 4.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "就这样，别再问",
                        fontSize = 12.sp,
                        color = InkMedium,
                        modifier = Modifier
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingLine(
    row: PendingRow,
    onClick: () -> Unit,
    trailingHint: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.merchantLabel,
                fontSize = 13.sp,
                color = InkStrong
            )
            Text(
                text = Dates.monthDay(Dates.toLocalDate(row.record.occurredAt)) +
                    " " + Dates.time(row.record.occurredAt),
                fontSize = 11.sp,
                color = InkWeak
            )
        }
        Text(
            text = QueryEngine.signedYuanText(row.record.amountCents),
            fontSize = 13.sp,
            color = InkMedium
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = trailingHint,
            fontSize = 11.sp,
            color = BrandBlue
        )
    }
}

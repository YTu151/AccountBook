package com.ytq.accountBook.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.assistant.AssistantEngine
import com.ytq.accountBook.data.query.QueryEngine
import com.ytq.accountBook.ui.components.AppCard
import com.ytq.accountBook.ui.components.CardDivider
import com.ytq.accountBook.ui.components.CardHeader
import com.ytq.accountBook.ui.records.RecordsIntent
import com.ytq.accountBook.ui.records.RecordsIntentBus
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.BrandBlueLight
import com.ytq.accountBook.ui.theme.CardBg
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.theme.PageBg
import java.time.YearMonth

/** 底部常驻快捷条件。月报特殊：它不走问答管道，走 monthly() */
private val QUICK_CHIPS = listOf("本月总额", "本月分类构成", "上月总额", "待确认几笔", "本月月报", "消费习惯排行")

/**
 * 查账小助手对话页。
 *
 * 界面只有三种回答形态：数字卡（本地算的）、拒答话术（本地查表的）、
 * 记忆提议卡（要你点确认的）。模型没有自由文本的落点 ——
 * 这是「不乱说」的最后一道结构性保障。
 *
 * [onOpenRecords] 给数字卡的「去明细」用：条件能无损映射才带过去，
 * 带不过去就只切页 —— 宁可让用户多点两下，也不带一个错条件。
 */
@Composable
fun AssistantScreen(onOpenRecords: () -> Unit = {}) {
    val context = LocalContext.current
    val app = context.applicationContext as AccountBookApplication
    // viewModel() 而不是 remember：Tab 切走再切回来，对话记录还在
    val vm: AssistantViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    // 新消息到达时滚到底。busy 期间「正在翻账本」也算一条高度
    LaunchedEffect(state.items.size, state.busy) {
        if (state.items.isNotEmpty()) {
            listState.animateScrollToItem((state.items.size - 1).coerceAtLeast(0))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
            .imePadding()
    ) {
        var showClearConfirm by remember { mutableStateOf(false) }

        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "查账小助手",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkStrong
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "问我：这个月钱花在哪了",
                    fontSize = 11.sp,
                    color = InkWeak
                )
                Spacer(Modifier.height(10.dp))
            }
            // 有对话才显示清空入口。点一下先确认——对话流虽然可再问，
            // 但「问过什么」是自己的历史，误删比多留烦人
            if (state.items.isNotEmpty()) {
                Text(
                    text = "清空",
                    fontSize = 12.sp,
                    color = InkWeak,
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .clickable { showClearConfirm = true }
                )
            }
        }

        if (showClearConfirm) {
            AlertDialog(
                onDismissRequest = { showClearConfirm = false },
                title = { Text("清空这段对话？") },
                text = { Text("对话记录会从账本里删掉，之后想再查重新问就行。") },
                confirmButton = {
                    TextButton(onClick = {
                        showClearConfirm = false
                        vm.clearChat()
                    }) { Text("清空", color = ExpenseRed) }
                },
                dismissButton = {
                    TextButton(onClick = { showClearConfirm = false }) { Text("先留着") }
                }
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.items) { item -> ChatEntry(item, vm, onOpenRecords) }
            if (state.busy) {
                item {
                    Text(
                        text = "查账小助手正在翻账本…",
                        fontSize = 12.sp,
                        color = InkWeak,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
            }
        }

        // ── 快捷条件，常驻。大部分时候点一下比打字快 ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QUICK_CHIPS.take(3).forEach { chip ->
                Chip(text = chip, onClick = { vm.quick(chip) })
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QUICK_CHIPS.drop(3).forEach { chip ->
                Chip(text = chip, onClick = { vm.quick(chip) })
            }
        }

        // ── 输入框 ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = state.input,
                onValueChange = vm::setInput,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        text = if (state.hasKey) "问一句，比如「上周打车花了多少」"
                        else "没配 key，先试试关键词搜索",
                        fontSize = 13.sp, color = InkWeak
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = CardBg,
                    unfocusedContainerColor = CardBg,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                )
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "发送",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (state.canSend) BrandBlue else InkWeak,
                modifier = Modifier
                    .background(
                        if (state.canSend) BrandBlueLight else Color.Transparent,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable(enabled = state.canSend) { vm.send(state.input) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun ChatEntry(item: ChatItem, vm: AssistantViewModel, onOpenRecords: () -> Unit) {
    when (item) {
        is ChatItem.User -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Text(
                text = item.text,
                fontSize = 14.sp,
                color = Color.White,
                modifier = Modifier
                    .background(BrandBlue, RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            )
        }

        is ChatItem.Answer -> AnswerCard(item.answer, onOpenRecords)
        is ChatItem.Reply -> ReplyCard(item.answer, vm)
        is ChatItem.Monthly -> MonthlyCard(item.answer)
        is ChatItem.Habits -> HabitsCard(item.answer, vm)
        is ChatItem.Proposal -> ProposalCard(item, vm)
    }
}

/** 数字卡。所有数字来自同一个 QueryResult —— 想对不上号都难 */
@Composable
private fun AnswerCard(a: AssistantEngine.AssistantAnswer.Answer, onOpenRecords: () -> Unit) {
    AppCard(shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp)) {
        CardHeader(title = a.conditionText)
        CardDivider()
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                // yuanText 自带 ¥，不要再拼一个 —— 会出现「¥¥5031.40」
                text = QueryEngine.yuanText(a.result.totalCents),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = InkStrong
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${a.result.count} 笔 · 日均 ${QueryEngine.yuanText(a.result.avgPerDayCents)}",
                fontSize = 12.sp,
                color = InkMedium
            )
            if (a.explain.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(text = a.explain, fontSize = 13.sp, color = InkMedium)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "去明细看这笔账 ›",
                fontSize = 13.sp,
                color = BrandBlue,
                modifier = Modifier
                    .background(BrandBlueLight, RoundedCornerShape(8.dp))
                    .clickable {
                        // 能映射就带条件过去，映射不了就只切页
                        a.spec.toRecordsIntent()?.let { RecordsIntentBus.send(it) }
                        onOpenRecords()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

/** 拒答 / 降级 / 离线。message 全部是本地话术表生成的，不是模型的自由文本 */
@Composable
private fun ReplyCard(answer: AssistantEngine.AssistantAnswer, vm: AssistantViewModel) {
    val message: String
    var suggestions: List<String> = emptyList()
    var extra: String? = null
    when (answer) {
        is AssistantEngine.AssistantAnswer.Refusal -> {
            message = answer.message
            suggestions = answer.suggestions
        }
        is AssistantEngine.AssistantAnswer.Fallback -> {
            message = "模型这会儿没答上来。先用「${answer.keyword}」搜出这些："
            extra = "${answer.result.count} 笔 · 合计 ${QueryEngine.yuanText(answer.result.totalCents)}"
        }
        is AssistantEngine.AssistantAnswer.Offline -> {
            message = answer.message
            extra = answer.result?.let {
                "${it.count} 笔 · 合计 ${QueryEngine.yuanText(it.totalCents)}"
            }
        }
        else -> message = "这个查账小助手答不了"
    }
    AppCard(shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp)) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(text = message, fontSize = 14.sp, color = InkStrong)
            if (extra != null) {
                Spacer(Modifier.height(6.dp))
                Text(text = extra, fontSize = 12.sp, color = InkMedium)
            }
            if (suggestions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { chip ->
                        Chip(text = chip, onClick = { vm.quick(chip) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthlyCard(a: AssistantEngine.AssistantAnswer.Monthly) {
    AppCard(shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp)) {
        CardHeader(title = "${a.result.rangeLabel} · 月报")
        CardDivider()
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (a.result.isEmpty) {
                Text(text = "${a.result.rangeLabel}没有任何记录", fontSize = 14.sp, color = InkStrong)
                return@Column
            }
            Text(
                text = QueryEngine.yuanText(a.result.totalCents),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = InkStrong
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${a.result.count} 笔 · 日均 ${QueryEngine.yuanText(a.result.avgPerDayCents)}",
                fontSize = 12.sp,
                color = InkMedium
            )
            if (a.lines.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                a.lines.forEach { line ->
                    Text(text = line, fontSize = 13.sp, color = InkMedium)
                    Spacer(Modifier.height(4.dp))
                }
            } else {
                Spacer(Modifier.height(8.dp))
                Text(text = "（模型没生成出可靠的旁白，只有数字卡）", fontSize = 11.sp, color = InkWeak)
            }
        }
    }
}

/** 消费习惯排行卡。排名与数字全来自本地聚合的 [AssistantEngine.AssistantAnswer.Habits.top] */
@Composable
private fun HabitsCard(a: AssistantEngine.AssistantAnswer.Habits, vm: AssistantViewModel) {
    AppCard(shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp)) {
        CardHeader(title = a.conditionText, subtitle = "消费习惯排行")
        CardDivider()
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            // 占比按上榜商户的合计算，口径在卡内自洽（Top5 之外的不掺进来）
            val topTotal = a.top.sumOf { it.totalCents }
            a.top.forEachIndexed { index, m ->
                val percent = if (topTotal > 0) Math.round(m.totalCents * 100.0 / topTotal) else 0
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${index + 1}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (index == 0) BrandBlue else InkWeak,
                        modifier = Modifier.width(20.dp)
                    )
                    Text(
                        text = m.merchant,
                        fontSize = 14.sp,
                        color = InkStrong,
                        fontWeight = if (index == 0) FontWeight.Medium else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${m.count} 笔 · ${QueryEngine.yuanText(m.totalCents)} · $percent%",
                        fontSize = 12.sp,
                        color = InkMedium
                    )
                }
                if (index < a.top.lastIndex) Spacer(Modifier.height(8.dp))
            }
            if (a.defaultedTime) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "这是全部时间的习惯。想看某个时间段吗？",
                    fontSize = 12.sp,
                    color = InkMedium
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(text = "这个月呢", onClick = { vm.quick("这个月呢") })
                    Chip(text = "今年呢", onClick = { vm.quick("今年呢") })
                }
            }
        }
    }
}

@Composable
private fun ProposalCard(item: ChatItem.Proposal, vm: AssistantViewModel) {
    val kindLabel = when (item.proposal.kind) {
        "ALIAS" -> "说法"
        "CORRECTION" -> "纠正"
        "PREFERENCE" -> "口径"
        else -> "事实"
    }
    AppCard(shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp)) {
        CardHeader(title = "记住这条？", subtitle = kindLabel)
        CardDivider()
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(text = "「${item.proposal.content}」", fontSize = 14.sp, color = InkStrong)
            if (item.confirmed) {
                Spacer(Modifier.height(8.dp))
                Text(text = "已记住。到「我的 → 小助手记忆」里随时改", fontSize = 12.sp, color = BrandBlue)
            } else {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "记住",
                        fontSize = 13.sp,
                        color = BrandBlue,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .background(BrandBlueLight, RoundedCornerShape(8.dp))
                            .clickable { vm.confirmProposal(item) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    Text(
                        text = "不用",
                        fontSize = 13.sp,
                        color = InkWeak,
                        modifier = Modifier
                            .clickable { vm.dismissProposal(item) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = InkMedium,
        modifier = Modifier
            .background(CardBg, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

// ── spec → 明细页条件的映射 ─────────────────────────────────────

/**
 * 只有「单月份 + 至多一个分类」能无损变成 RecordsIntent。
 * 复杂条件（自定义区间/排除/关键词）带不过去就返回 null ——
 * 与其带一个错条件，不如让用户多点两下。
 */
private fun com.ytq.accountBook.data.query.QuerySpec.toRecordsIntent(): RecordsIntent? {
    val month = when (preset) {
        com.ytq.accountBook.data.query.TimePreset.THIS_MONTH -> YearMonth.now()
        com.ytq.accountBook.data.query.TimePreset.LAST_MONTH -> YearMonth.now().minusMonths(1)
        com.ytq.accountBook.data.query.TimePreset.CUSTOM -> customFrom?.let { YearMonth.from(it) }
        else -> null
    } ?: return null
    return RecordsIntent(month, categoryIds.singleOrNull(), unclassifiedOnly)
}

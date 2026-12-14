package com.ytq.accountBook.ui.records

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ytq.accountBook.data.entity.BillRecord
import com.ytq.accountBook.data.entity.Category
import com.ytq.accountBook.data.query.CategorySum
import com.ytq.accountBook.data.query.QueryEngine
import com.ytq.accountBook.ui.components.AppCard
import com.ytq.accountBook.ui.components.CardDivider
import com.ytq.accountBook.ui.components.CardHeader
import com.ytq.accountBook.ui.components.EmptyHint
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.util.Dates
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * 明细页。承载 80% 的使用时间。
 *
 * 三层结构（从上到下）：概览卡 → 按天分组的日期卡 → 分类排行。
 * 日期卡是「容器卡」，卡头左日期右小计，卡内多条流水用细线分隔；
 * 刻意**没有**做成「每笔一张卡」：一笔吃掉 90dp 以上，一屏从 6 条掉到 3 条，
 * 而且金融列表每行独立成块时，扫视金额反而更难纵向比对。
 */
@Composable
fun RecordsScreen(
    onAddRecord: () -> Unit,
    onOpenRecord: (Long) -> Unit,
    onCopyRecord: (Long) -> Unit = {},
    onOpenPending: () -> Unit = {},
    viewModel: RecordsViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showFilter by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<BillRecord?>(null) }
    var deleteTarget by remember { mutableStateOf<BillRecord?>(null) }

    val categoryById = state.categoryById

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            RecordsTopBar(
                monthLabel = state.monthLabel,
                timeLabel = state.filter.topTimeLabel(),
                filterActive = state.filter.hasAny,
                onPrevMonth = viewModel::prevMonth,
                onNextMonth = viewModel::nextMonth,
                onTitleClick = viewModel::backToThisMonth,
                onFilterClick = { showFilter = true },
                onAddClick = onAddRecord
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "overview") {
                    OverviewCard(
                        totalText = QueryEngine.signedYuanText(state.result.totalCents),
                        count = state.result.count,
                        avgText = QueryEngine.yuanText(state.result.avgPerDayCents),
                        autoCount = state.result.autoCount,
                        specLabel = state.specLabel,
                        filterActive = state.filter.hasAny,
                        onClearFilter = viewModel::clearFilter
                    )
                }

                if (state.pendingCount > 0) {
                    item(key = "pending") {
                        PendingBar(
                            count = state.pendingCount,
                            // P1 时这里是套一个「只看待确认」的筛选；P4 有了独立的
                            // 待确认页（能整组确认、能「不再问」），直接跳过去更有用 ——
                            // 筛选只把列表变短，没给你任何处理手段
                            onClick = onOpenPending
                        )
                    }
                }

                // 按天分组。日期卡头里已含日期，所以不再做吸顶 ——
                // 吸顶条会和卡片圆角打架，而且卡本身就是边界
                run {
                    val byDay = state.result.records.groupBy { Dates.toLocalDate(it.occurredAt) }
                    val days = byDay.keys.sortedDescending()
                    days.forEach { date ->
                        val rows = byDay.getValue(date)
                        val dayTotal = rows.sumOf { it.amountCents }
                        item(key = "day-$date") {
                            DayCard(
                                date = date,
                                rows = rows,
                                dayTotalCents = dayTotal,
                                categoryById = categoryById,
                                onClick = { onOpenRecord(it.id) },
                                onLongClick = { actionTarget = it }
                            )
                        }
                    }
                }

                if (state.result.isEmpty && !state.loading) {
                    item(key = "empty") {
                        EmptyHint(
                            text = if (state.filter.hasAny) "没有符合条件的结果" else "${state.monthLabel}还没有记录",
                            action = {
                                Text(
                                    text = "记一笔",
                                    fontSize = 14.sp,
                                    color = BrandBlue,
                                    modifier = Modifier
                                        .border(1.dp, BrandBlue, RoundedCornerShape(10.dp))
                                        .clickable { onAddRecord() }
                                        .padding(horizontal = 16.dp, vertical = 7.dp)
                                )
                            }
                        )
                    }
                }

                if (state.result.byCategory.isNotEmpty()) {
                    item(key = "rank") {
                        RankCard(
                            rows = state.result.byCategory,
                            totalCents = state.result.totalCents,
                            title = "分类排行",
                            subtitle = state.result.rangeLabel
                        )
                    }
                }

                item(key = "tail") { Spacer(Modifier.height(8.dp)) }
            }
        }
    }

    if (showFilter) {
        FilterSheet(
            current = state.filter,
            categories = state.categories,
            monthLabel = state.monthLabel,
            month = state.month,
            onDismiss = { showFilter = false },
            onApply = {
                viewModel.applyFilter(it)
                showFilter = false
            }
        )
    }

    // 长按出菜单。用对话框而不是下拉菜单：列表里定位锚点容易歪，
    // 而且这几个动作都是「对这笔记做什么」，值得一次性摆清楚。
    // 动作用竖排文字列，不塞进底部按钮条 —— 三个 TextButton 挤在一行，
    // 「移到回收站」会被折成两行，而且删除和复制挨着放太容易点错
    actionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text("这笔记", fontSize = 16.sp, color = InkStrong) },
            text = {
                Column {
                    Text(
                        text = "${QueryEngine.signedYuanText(target.amountCents)} · " +
                            (categoryById[target.categoryId]?.name ?: "未分类"),
                        fontSize = 13.sp,
                        color = InkMedium
                    )
                    Spacer(Modifier.height(6.dp))

                    DialogAction(text = "修改这一笔", color = InkStrong) {
                        actionTarget = null
                        onOpenRecord(target.id)
                    }
                    DialogAction(text = "复制一笔（日期换成今天）", color = InkStrong) {
                        actionTarget = null
                        onCopyRecord(target.id)
                    }
                    DialogAction(text = "移到回收站", color = ExpenseRed) {
                        actionTarget = null
                        deleteTarget = target
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTarget = null }) { Text("取消", color = InkMedium) }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("移到回收站？", fontSize = 16.sp, color = InkStrong) },
            // 按钮上写什么，用户就以为发生了什么。写「删除」然后偷偷留着是欺骗；
            // 写「移到回收站」，你才知道还有退路
            text = {
                Text(
                    text = "${QueryEngine.signedYuanText(target.amountCents)} · ${categoryById[target.categoryId]?.name ?: "未分类"} · ${Dates.monthDay(Dates.toLocalDate(target.occurredAt))}\n可以随时恢复，不会影响已有统计。",
                    fontSize = 14.sp,
                    color = InkMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.id
                    deleteTarget = null
                    viewModel.delete(id)
                    scope.launch {
                        val r = snackbar.showSnackbar(
                            message = "已移到回收站",
                            actionLabel = "撤销",
                            duration = SnackbarDuration.Short
                        )
                        if (r == SnackbarResult.ActionPerformed) viewModel.restore(id)
                    }
                }) { Text("移到回收站", color = ExpenseRed) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消", color = InkMedium) }
            }
        )
    }
}

@Composable
private fun RecordsTopBar(
    monthLabel: String,
    /** 自定义时间生效时的顶栏标签（「2026年10月」「12月1日～至今」），null = 显示月份 */
    timeLabel: String?,
    filterActive: Boolean,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onTitleClick: () -> Unit,
    onFilterClick: () -> Unit,
    onAddClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "‹",
            fontSize = 22.sp,
            color = if (timeLabel != null) InkWeak else InkMedium,
            modifier = Modifier
                .clickable(onClick = onPrevMonth)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
        Text(
            text = timeLabel ?: monthLabel,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            color = if (timeLabel != null) BrandBlue else InkStrong,
            modifier = Modifier
                .clickable(onClick = onTitleClick)
                .padding(horizontal = 4.dp, vertical = 2.dp)
        )
        Text(
            text = "›",
            fontSize = 22.sp,
            color = if (timeLabel != null) InkWeak else InkMedium,
            modifier = Modifier
                .clickable(onClick = onNextMonth)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )

        Spacer(Modifier.weight(1f))

        // 筛选：有生效条件时角标变实心蓝点，保证「现在看的不是全部」这件事不会被忘掉
        Box(
            modifier = Modifier
                .size(26.dp)
                .clickable(onClick = onFilterClick),
            contentAlignment = Alignment.Center
        ) {
            FilterGlyph(color = if (filterActive) BrandBlue else InkMedium)
            if (filterActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(6.dp)
                        .background(BrandBlue, RoundedCornerShape(3.dp))
                )
            }
        }

        Spacer(Modifier.width(6.dp))

        // ＋ 是这个 App 唯一的手动入口。主路径是自动抓通知，手记是兜底，
        // 所以它不占拇指黄金区（不做 FAB），只在右上角
        Box(
            modifier = Modifier
                .size(26.dp)
                .border(1.2.dp, BrandBlue, RoundedCornerShape(8.dp))
                .clickable(onClick = onAddClick),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "+", color = BrandBlue, fontSize = 17.sp)
        }
    }
}

/** 对话框里的一行动作。整行可点，不用 TextButton —— 它的内边距把可点区域缩成了一小块 */
@Composable
private fun DialogAction(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 15.sp,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp)
    )
}

/** 三条长度递减的横线 = 筛选。不引图标库，省 1MB */
@Composable
private fun FilterGlyph(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.5.dp.toPx()
        listOf(0.18f to 1.0f, 0.5f to 0.7f, 0.82f to 0.42f).forEach { (y, widthRatio) ->
            drawLine(
                color = color,
                start = Offset(w * (1f - widthRatio) / 2f, h * y),
                end = Offset(w * (1f + widthRatio) / 2f, h * y),
                strokeWidth = stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}

/** 汇总卡：没有卡头，直接放数字 */
@Composable
private fun OverviewCard(
    totalText: String,
    count: Int,
    avgText: String,
    autoCount: Int,
    specLabel: String,
    filterActive: Boolean,
    onClearFilter: () -> Unit
) {
    AppCard {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(text = "支出合计", fontSize = 12.sp, color = InkMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = totalText,
                fontSize = 32.sp,
                fontWeight = FontWeight.SemiBold,
                color = InkStrong
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "$count 笔 · 日均 $avgText · 其中 $autoCount 笔自动记录",
                fontSize = 12.sp,
                color = InkMedium
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = specLabel,
                    fontSize = 11.sp,
                    color = if (filterActive) BrandBlue else InkWeak,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (filterActive) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "清除条件",
                        fontSize = 11.sp,
                        color = BrandBlue,
                        modifier = Modifier.clickable(onClick = onClearFilter)
                    )
                }
            }
        }
    }
}

/** 待确认红条。它是警报类信息，不放进卡片 —— 混在账目里会被当成一行账 */
@Composable
private fun PendingBar(count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ExpenseRed.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = "!", fontSize = 13.sp, color = ExpenseRed, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$count 笔分类待确认",
            fontSize = 13.sp,
            color = ExpenseRed
        )
        Spacer(Modifier.weight(1f))
        Text(text = "去确认 ›", fontSize = 12.sp, color = ExpenseRed)
    }
}

/** 容器卡：一天一张，卡头左日期右小计 */
@Composable
private fun DayCard(
    date: LocalDate,
    rows: List<BillRecord>,
    dayTotalCents: Long,
    categoryById: Map<Long, Category>,
    onClick: (BillRecord) -> Unit,
    onLongClick: (BillRecord) -> Unit
) {
    AppCard {
        CardHeader(
            title = Dates.dayHead(date),
            trailing = "小计 ${QueryEngine.signedYuanText(dayTotalCents)}"
        )
        rows.forEachIndexed { index, record ->
            if (index > 0) CardDivider()
            RecordRow(
                record = record,
                category = record.categoryId?.let { categoryById[it] },
                onClick = { onClick(record) },
                onLongClick = { onLongClick(record) }
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}

/**
 * 分类排行（P1 用纯文字，P2 换成环形图 + 排行）。
 *
 * 它的数字和概览卡来自同一个 QueryResult，所以两处必定一致 ——
 * 这里再放一个「合计」，是为了让你一眼能核对，而不用信我的话。
 */
@Composable
private fun RankCard(
    rows: List<CategorySum>,
    totalCents: Long,
    title: String,
    subtitle: String
) {
    AppCard {
        CardHeader(
            title = title,
            subtitle = subtitle,
            trailing = "合计 ${QueryEngine.signedYuanText(totalCents)}"
        )
        rows.forEachIndexed { index, row ->
            if (index > 0) CardDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = row.emoji, fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = row.name,
                    fontSize = 14.sp,
                    color = if (row.categoryId == null) InkWeak else InkStrong,
                    modifier = Modifier.weight(1f)
                )
                Text(text = "${row.count} 笔", fontSize = 11.sp, color = InkWeak)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = QueryEngine.signedYuanText(row.totalCents),
                    fontSize = 14.sp,
                    color = InkStrong
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${percent(row.totalCents, totalCents)}%",
                    fontSize = 11.sp,
                    color = InkMedium,
                    modifier = Modifier.width(34.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

private fun percent(part: Long, total: Long): Int =
    if (total == 0L) 0 else (part * 100.0 / total).roundToInt()

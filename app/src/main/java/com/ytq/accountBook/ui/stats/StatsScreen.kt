package com.ytq.accountBook.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ytq.accountBook.data.query.QueryEngine
import com.ytq.accountBook.data.query.StatsCalc
import com.ytq.accountBook.ui.components.AppCard
import com.ytq.accountBook.ui.components.CardDivider
import com.ytq.accountBook.ui.components.CardHeader
import com.ytq.accountBook.ui.components.EmptyHint
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.ChartOther
import com.ytq.accountBook.ui.theme.ChartPalette
import com.ytq.accountBook.ui.theme.ChartRankRest
import com.ytq.accountBook.ui.theme.ChartUnclassified
import com.ytq.accountBook.ui.theme.DividerColor
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.theme.RefundGreen
import java.time.LocalDate
import java.time.YearMonth

/**
 * 统计页。只回答一个问题：**我的钱花在哪了。**
 *
 * 支持月 / 周 / 年三种粒度（顶栏 chip 切换），四块内容共用一次数据库查询
 * （[StatsViewModel] 里捞一个覆盖趋势+环比的窗口）：
 * 概览卡、环形图、排行、趋势。它们各自截取同一份数据的不同视图，
 * 所以「排行之和 = 概览卡」不是两处算法碰巧写得一样，而是结构上就只有一份数。
 */
@Composable
fun StatsScreen(
    onAddRecord: () -> Unit = {},
    /**
     * 点排行里的一行 → 带着「这段时间 + 这个分类」跳去明细页。
     *
     * [month] 是月档的年月；[from]/[to] 是周/年档的自定义区间（月档为 null，
     * 明细页按 [month] 整月看并保留月份导航）。分类 id（null 表示未分类）、
     * [unclassified] 是否只看未分类。
     * 不在本页直接做跳转，是因为下一跳去哪由导航层决定（现在切 Tab，
     * 将来要在小助手页复用同一个口子也不影响这里）。
     */
    onOpenCategory: (
        month: YearMonth,
        from: LocalDate?,
        to: LocalDate?,
        categoryId: Long?,
        unclassified: Boolean
    ) -> Unit = { _, _, _, _, _ -> },
    viewModel: StatsViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    // 换周期等于换了一整页内容。不回到顶部的话，你点完趋势柱会停在页面底部，
    // 只看见柱子颜色变了，以为「点了没反应」—— 真正变了的概览卡在屏幕外面
    LaunchedEffect(state.periodLabel) {
        listState.scrollToItem(0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StatsTopBar(
            periodLabel = state.periodLabel,
            period = state.period,
            isCurrentPeriod = state.isCurrentPeriod,
            onPrev = viewModel::prevPeriod,
            onNext = viewModel::nextPeriod,
            onBack = viewModel::backToCurrent,
            onSelectPeriod = viewModel::selectPeriod
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "overview") {
                OverviewCard(state)
            }

            when {
                state.loading -> Unit

                state.isEmpty -> item(key = "empty") {
                    // 「这个周期没花钱」和「忘了记」在屏幕上长得一模一样。
                    // 补一句近 6 个周期的峰值，你才知道是真空还是断记录了
                    EmptyHint(
                        text = "${state.periodLabel}还没有记录",
                        hint = peakHint(state.trend, state.trendHead)
                    ) {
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
                }

                // 正负相抵到 0：不画空圆环，直接说清楚发生了什么
                state.isNullified -> item(key = "nullified") {
                    NullifiedCard(
                        periodLabel = state.periodLabel,
                        count = state.result.count,
                        refundCount = state.rankRows.count { it.isRefund }
                    )
                }

                else -> {
                    item(key = "donut") {
                        DonutCard(
                            slices = state.slices,
                            totalCents = state.result.totalCents,
                            count = state.result.count
                        )
                    }
                    item(key = "rank") {
                        RankCard(
                            rows = state.rankRows,
                            totalCents = state.result.totalCents,
                            periodWord = state.periodWord,
                            onOpenCategory = { row ->
                                // 月档只传月份（明细页保留月份导航）；周/年档传精确区间
                                val from = when (state.period) {
                                    StatsPeriod.MONTH -> null
                                    StatsPeriod.WEEK -> state.weekStart
                                    StatsPeriod.YEAR -> LocalDate.of(state.year, 1, 1)
                                }
                                val to = when (state.period) {
                                    StatsPeriod.MONTH -> null
                                    StatsPeriod.WEEK -> state.weekStart.plusDays(6)
                                    StatsPeriod.YEAR -> LocalDate.of(state.year, 12, 31)
                                }
                                onOpenCategory(
                                    state.month,
                                    from,
                                    to,
                                    row.categoryId,
                                    row.categoryId == null
                                )
                            }
                        )
                    }
                    item(key = "trend") {
                        TrendCard(
                            points = state.trend,
                            head = state.trendHead,
                            progressNote = state.progressNote,
                            onSelect = viewModel::selectTrend
                        )
                    }
                }
            }

            item(key = "tail") { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun StatsTopBar(
    periodLabel: String,
    period: StatsPeriod,
    isCurrentPeriod: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onSelectPeriod: (StatsPeriod) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "‹",
                fontSize = 22.sp,
                color = InkMedium,
                modifier = Modifier
                    .clickable(onClick = onPrev)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Text(
                text = periodLabel,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = InkStrong,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
            Text(
                text = "›",
                fontSize = 22.sp,
                color = InkMedium,
                modifier = Modifier
                    .clickable(onClick = onNext)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Spacer(Modifier.weight(1f))
            if (!isCurrentPeriod) {
                Text(
                    text = when (period) {
                        StatsPeriod.MONTH -> "回到本月"
                        StatsPeriod.WEEK -> "回到本周"
                        StatsPeriod.YEAR -> "回到今年"
                    },
                    fontSize = 12.sp,
                    color = BrandBlue,
                    modifier = Modifier
                        .clickable(onClick = onBack)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        // 粒度切换。三个 chip 挨着放，选中的用品牌色实心 ——
        // 这排 chip 是本页唯一的新增控件，样式跟着筛选器那套走
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(StatsPeriod.WEEK to "周", StatsPeriod.MONTH to "月", StatsPeriod.YEAR to "年")
                .forEach { (p, label) ->
                    val selected = p == period
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        color = if (selected) Color.White else InkMedium,
                        modifier = Modifier
                            .background(
                                if (selected) BrandBlue else DividerColor,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable { onSelectPeriod(p) }
                            .padding(horizontal = 18.dp, vertical = 5.dp)
                    )
                }
        }
    }
}

@Composable
private fun OverviewCard(state: StatsUiState) {
    val title = "${state.overviewWord}支出"
    AppCard {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(text = title, fontSize = 12.sp, color = InkMedium)
            Spacer(Modifier.height(4.dp))
            // 首次组合时 state 还是初始值（总额 0），直接渲染会闪一下 ¥0.00 ——
            // 那个数字是错的，一闪而过也会被记住。加载中先摆一个占位符
            Text(
                text = if (state.loading) "—" else QueryEngine.signedYuanText(state.result.totalCents),
                fontSize = 32.sp,
                fontWeight = FontWeight.SemiBold,
                color = InkStrong
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (state.loading) "" else buildString {
                    append("${state.result.count} 笔 · 日均 ${QueryEngine.yuanText(state.result.avgPerDayCents)}")
                    state.comparison?.let { c ->
                        // 基期为 0 时算不出百分比，直说「上期无记录」，
                        // 不写「较上月同期 无同期数据」那种绕两圈的句子
                        if (c.deltaPercent == null) {
                            append(" · ${state.baseEmptyWord}")
                        } else {
                            append(" · ${c.label} ${formatDelta(c.deltaPercent)}")
                        }
                    }
                },
                fontSize = 12.sp,
                color = InkMedium
            )
        }
    }
}

private fun formatDelta(d: Double): String {
    // 箭头比符号先被眼睛抓到：+96.1% 要读三个字符才知道是涨，
    // ↑96.1% 一眼就是涨。支出涨是坏消息，但这里不上色 ——
    // 红色在这一页已经代表「未分类」了，两种含义混在一起会看错
    val arrow = when {
        d > 0.05 -> "↑"
        d < -0.05 -> "↓"
        else -> "→"
    }
    val sign = if (d > 0.05) "+" else ""
    return "$arrow$sign${"%.1f".format(d)}%"
}

/**
 * 空态时的一句对照。当前周期一笔没有，不代表你平时不花钱 ——
 * 用近 6 个周期的峰值当参照，一眼能判断「是省钱了」还是「记录断了」
 */
private fun peakHint(points: List<TrendUi>, trendHead: String): String? {
    val peak = points.filter { it.cents > 0 }.maxByOrNull { it.cents } ?: return null
    return "${trendHead}里 ${peak.desc}花得最多，${QueryEngine.yuanText(peak.cents)}"
}

@Composable
private fun NullifiedCard(periodLabel: String, count: Int, refundCount: Int) {
    AppCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "$periodLabel 支出与退款相抵", fontSize = 15.sp, color = InkStrong)
            Spacer(Modifier.height(6.dp))
            Text(text = "净支出 ¥0.00", fontSize = 13.sp, color = InkMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "共 $count 笔记录，其中 $refundCount 笔为退款。负号表示这笔在冲减支出。",
                fontSize = 11.sp,
                color = InkWeak
            )
        }
    }
}

/**
 * 环形图。
 *
 * 三个必须守住的点（技术方案 7.5）：
 * - 最多 8 瓣，未分类占名额而不是额外加一瓣
 * - 各瓣百分比之和正好 100%（由 [StatsCalc.slices] 的最大余数法保证）
 * - 负净额的分类不占扇区，但排行里如实显示
 */
@Composable
private fun DonutCard(slices: List<StatsCalc.Slice>, totalCents: Long, count: Int) {
    AppCard {
        CardHeader(
            title = "钱花在哪",
            subtitle = if (slices.size > 1) "共 ${slices.size} 类" else null
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(186.dp),
            contentAlignment = Alignment.Center
        ) {
            DonutChart(
                slices = slices,
                modifier = Modifier.size(166.dp)
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text = "净支出", fontSize = 11.sp, color = InkMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = QueryEngine.signedYuanText(totalCents),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkStrong
                )
                Spacer(Modifier.height(2.dp))
                Text(text = "$count 笔", fontSize = 11.sp, color = InkWeak)
            }
        }

        // 图例两列排：8 个单列会占掉 320dp，比图还高。
        // 颜色必须按 slices 的下标取，和环形图用的是同一个序号 ——
        // 两处各算一次就会对不上色
        slices.mapIndexed { i, s -> i to s }.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                pair.forEachIndexed { i, (index, s) ->
                    // 两列之间必须留空隙：不留的话「49%」会紧贴第二列的「餐饮」，
                    // 读起来像「餐饮占 49%」
                    if (i > 0) Spacer(Modifier.width(14.dp))
                    LegendItem(
                        slice = s,
                        color = sliceColor(s, index),
                        single = slices.size == 1,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun RowScope.LegendItem(
    slice: StatsCalc.Slice,
    color: Color,
    single: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = slice.name,
            fontSize = 12.sp,
            color = if (slice.isUnclassified) InkMedium else InkStrong,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!single) {
            Spacer(Modifier.width(4.dp))
            Text(text = "${slice.percent}%", fontSize = 11.sp, color = InkMedium)
        }
    }
}

@Composable
private fun DonutChart(slices: List<StatsCalc.Slice>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (slices.isEmpty()) return@Canvas
        val stroke = 22.dp.toPx()
        val d = size.minDimension - stroke
        val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
        val arcSize = Size(d, d)
        // 只有一瓣时不留缝：整圆有缺口会像没画完
        val gap = if (slices.size > 1) 1.6f else 0f

        var start = -90f
        slices.forEachIndexed { index, s ->
            val sweep = s.percent * 3.6f
            drawArc(
                color = sliceColor(s, index),
                startAngle = start,
                sweepAngle = (sweep - gap).coerceAtLeast(0.6f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Butt)
            )
            start += sweep
        }
    }
}

/** 三处颜色映射的唯一出处：环形、图例、排行条。改一处就全改 */
private fun sliceColor(slice: StatsCalc.Slice, rankSlot: Int): Color = when {
    slice.isUnclassified -> ChartUnclassified
    slice.isOther -> ChartOther
    else -> ChartPalette[rankSlot.coerceIn(0, ChartPalette.lastIndex)]
}

@Composable
private fun RankCard(
    rows: List<StatsCalc.RankRow>,
    totalCents: Long,
    periodWord: String,
    onOpenCategory: (StatsCalc.RankRow) -> Unit
) {
    AppCard {
        CardHeader(
            title = "分类排行",
            trailing = "合计 ${QueryEngine.signedYuanText(totalCents)}"
        )
        rows.forEachIndexed { index, row ->
            if (index > 0) CardDivider()
            RankRow(row, periodWord, onClick = { onOpenCategory(row) })
        }
        // 能点这件事必须写出来：整个 App 没有一处用「›」暗示可点，
        // 光靠颜色和留白，用户不会去点一行看起来只是数据的表格
        Text(
            text = "点一行，看这类钱的每一笔",
            fontSize = 10.sp,
            color = InkWeak,
            modifier = Modifier.padding(start = 14.dp, top = 8.dp)
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun RankRow(row: StatsCalc.RankRow, periodWord: String, onClick: () -> Unit) {
    val barColor = when {
        row.slot == -2 -> ChartUnclassified
        row.slot >= 0 -> ChartPalette[row.slot.coerceAtMost(ChartPalette.lastIndex)]
        else -> ChartRankRest
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = row.emoji, fontSize = 14.sp)
        Spacer(Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.name,
                fontSize = 13.sp,
                color = if (row.categoryId == null) InkMedium else InkStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(5.dp))
            if (row.isRefund) {
                // 净额为负：不画条（没有正向长度可画），但金额照实显示。
                // 藏成 0 会让「排行之和 = 合计」对不上
                Text(text = "${periodWord}净退款", fontSize = 10.sp, color = RefundGreen)
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(DividerColor, RoundedCornerShape(2.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((row.percent ?: 0).coerceAtLeast(2) / 100f)
                            .fillMaxHeight()
                            .background(barColor, RoundedCornerShape(2.dp))
                    )
                }
            }
        }

        Spacer(Modifier.width(12.dp))
        Text(
            text = QueryEngine.signedYuanText(row.cents),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (row.isRefund) RefundGreen else InkStrong,
            textAlign = TextAlign.End
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = when {
                row.percent == null -> "—"
                row.percent == 0 -> "<1%"
                else -> "${row.percent}%"
            },
            fontSize = 11.sp,
            color = InkWeak,
            modifier = Modifier.width(32.dp)
        )
    }
}

/**
 * 趋势柱。月/周/年三种粒度在这里长成同一张图（[TrendUi] 已把桶折齐）。
 *
 * 最后一根柱天然比前面矮（当前周期没过完）。不标出来的话，
 * 你会以为自己这个周期省钱了 —— 所以它是半透明的，下面还有一行说明。
 * 点任一柱切到那个周期，这是「看见异常就想钻进去」的自然动作。
 */
@Composable
private fun TrendCard(
    points: List<TrendUi>,
    head: String,
    progressNote: String?,
    onSelect: (Int) -> Unit
) {
    AppCard {
        CardHeader(title = head)
        val max = points.maxOfOrNull { it.cents }?.coerceAtLeast(1L) ?: 1L

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            points.forEachIndexed { index, p ->
                val isLast = index == points.lastIndex
                val barHeight = (86f * p.cents / max)
                    .coerceAtLeast(if (p.cents > 0L) 4f else 1.5f)
                    .dp
                val color = when {
                    p.partial -> BrandBlue.copy(alpha = 0.28f)
                    isLast -> BrandBlue
                    else -> BrandBlue.copy(alpha = 0.45f)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = StatsCalc.shortYuan(p.cents),
                        fontSize = 9.sp,
                        color = if (isLast) InkMedium else InkWeak,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .height(barHeight)
                            .background(color, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = p.label,
                        fontSize = 10.sp,
                        color = if (isLast) InkStrong else InkWeak
                    )
                }
            }
        }

        if (progressNote != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = progressNote,
                fontSize = 10.sp,
                color = InkWeak,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

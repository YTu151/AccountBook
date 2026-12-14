package com.ytq.accountBook.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ytq.accountBook.data.entity.Category
import com.ytq.accountBook.data.query.OrderBy
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.BrandBlueLight
import com.ytq.accountBook.ui.theme.CardBg
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.PageBg
import java.time.LocalDate
import java.time.YearMonth

/**
 * 筛选面板。
 *
 * 时间条件故意不在这里 —— 明细页顶栏已经能按月翻，
 * 再放一套时间选择就会出现「顶栏 12 月、条件写上月」的矛盾。
 * 这是 QuerySpec 能力的取舍，不是遗漏：跨月查询是 P6 小助手和导出的活。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(
    current: FilterState,
    categories: List<Category>,
    monthLabel: String,
    /** 顶栏当前月份。范围档滚轮没选过时用它当默认值 */
    month: YearMonth,
    onDismiss: () -> Unit,
    onApply: (FilterState) -> Unit
) {
    var draft by remember { mutableStateOf(current) }

    // 时间两档模式和滚轮都是面板本地状态，点「应用」才写回 draft ——
    // 滑一半不应用就关掉，不会污染现有筛选
    // 精确在前、默认打开就是精确档（值 = 全部）；已挂着范围筛选时打开显示范围档
    var preciseMode by remember {
        mutableStateOf(current.precise != null || (current.customFrom == null && current.customTo == null))
    }
    // 精确档：默认「全部」（查全部时间），年轮顺序为 全部 → 今年 → 往年
    var wheelYear by remember { mutableStateOf(if (current.precise == null) null else current.precise.year) }
    var wheelMonth by remember { mutableStateOf(current.precise?.month) }
    var wheelDay by remember { mutableStateOf(current.precise?.day) }

    // 范围档：起点三轮 + 终点三轮。月/日轮首项「不限」，与精确档对齐：
    // 起点月不限 = 从 1 月 1 日起、日不限 = 从当月 1 日起；
    // 终点月不限 = 查到 12 月 31 日、日不限 = 查到那个月最后一天；终点年轮首项「至今」。
    // 没选过就用「本月 1 日～至今」当默认，跟顶栏月份对齐
    val defaultFrom = current.customFrom ?: month.atDay(1)
    var fromY by remember { mutableStateOf(defaultFrom.year) }
    var fromM by remember { mutableStateOf<Int?>(defaultFrom.monthValue) }   // null = 不限
    var fromD by remember { mutableStateOf<Int?>(defaultFrom.dayOfMonth) }   // null = 不限
    val defaultTo = current.customTo
    var toY by remember { mutableStateOf(defaultTo?.year) }                  // null = 至今
    var toM by remember { mutableStateOf<Int?>(defaultTo?.monthValue) }      // null = 不限
    var toD by remember { mutableStateOf<Int?>(defaultTo?.dayOfMonth) }      // null = 不限（非至今）

    /** 跟随顶栏 = draft 里没有自定义时间，滚轮只是预备值，应用时不写回 */
    var followMonth by remember { mutableStateOf(current.customFrom == null && current.customTo == null) }

    // 换月后日数收缩（1/31 → 2 月），把日夹回当月最大值，避免应用出 2 月 31 日；
    // 月不限时日一定也是不限（联动归零），不用夹。
    // 委托属性不能 smart cast，先取局部快照再判空
    val clampFromD = {
        val m = fromM
        val d = fromD
        if (m != null && d != null) {
            val max = YearMonth.of(fromY, m).lengthOfMonth()
            if (d > max) fromD = max
        }
    }
    val clampToD = {
        val y = toY
        val m = toM
        val d = toD
        if (y != null && m != null && d != null) {
            val max = YearMonth.of(y, m).lengthOfMonth()
            if (d > max) toD = max
        }
    }

    // skipPartiallyExpanded = true 必须加。默认为 false 时面板先停在一半高度，
    // 而这一屏的内容（时间 + 分类 22 个 + 关键词 + 金额 + 排序 + 按钮）比一半高，
    // 结果就是「应用」按钮被挡在屏幕外，用户以为面板坏了
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "筛选", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = InkStrong)
                Spacer(Modifier.width(8.dp))
                Text(text = "顶栏月份：$monthLabel", fontSize = 12.sp, color = InkMedium)
            }

            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "时间范围", fontSize = 12.sp, color = InkMedium)
                Spacer(Modifier.weight(1f))
                SelectChip(
                    label = "精确",
                    selected = preciseMode,
                    onClick = { preciseMode = true }
                )
                Spacer(Modifier.width(8.dp))
                SelectChip(
                    label = "范围",
                    selected = !preciseMode,
                    onClick = { preciseMode = false }
                )
            }
            Spacer(Modifier.height(10.dp))
            if (!preciseMode) {
                Column {
                RangeWheels(
                    fromY = fromY, fromM = fromM, fromD = fromD,
                    toY = toY, toM = toM, toD = toD,
                    onFromY = { followMonth = false; fromY = it; clampFromD() },
                    onFromM = {
                        followMonth = false; fromM = it
                        // 月不限 → 日失去意义一并归零；选了具体月把日夹回当月最大值
                        if (it == null) fromD = null else clampFromD()
                    },
                    onFromD = { followMonth = false; fromD = it },
                    onToY = { y ->
                        followMonth = false
                        // 「至今」= 不设上限，月/日轮禁用；
                        // 从「至今」滚到具体年份 → 回落为整年（月/日不限），随后可微调
                        toY = y
                        if (y == null) {
                            toM = null
                            toD = null
                        } else clampToD()
                    },
                    onToM = {
                        followMonth = false; toM = it
                        if (it == null) toD = null else clampToD()
                    },
                    onToD = { followMonth = false; toD = it }
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (followMonth) "现在是跟随顶栏月份；动了滚轮再点「应用」就按滚轮查" else "按滚轮的起止日期查（月/日「不限」= 查整月/整年；终点年「至今」= 不设上限）",
                    fontSize = 11.sp,
                    color = InkMedium
                )
                    if (!followMonth) {
                        TextButton(onClick = { followMonth = true }) {
                            Text("放弃滚轮，跟随顶栏月份", fontSize = 13.sp, color = InkMedium)
                        }
                    }
                }
            } else {
                PreciseWheels(
                    year = wheelYear,
                    month = wheelMonth,
                    day = wheelDay,
                    onYear = {
                        wheelYear = it
                        // 选「全部」年后月/日失去意义，一并归零
                        if (it == null) {
                            wheelMonth = null
                            wheelDay = null
                        }
                    },
                    onMonth = {
                        wheelMonth = it
                        if (it == null) {
                            wheelDay = null
                        } else if (wheelDay != null && wheelDay!! > YearMonth.of(wheelYear!!, it).lengthOfMonth()) {
                            // 换到小月（如 1/31 → 2 月）时把日夹回当月最大值
                            wheelDay = YearMonth.of(wheelYear!!, it).lengthOfMonth()
                        }
                    },
                    onDay = { wheelDay = it }
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("分类（可多选）")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 「未分类」是独立的一维（categoryId 为 null 塞不进 Set<Long>），
                // 和普通分类互斥：选了它就清掉分类多选，反之亦然，
                // 否则两个条件同时生效时一条都查不出来
                SelectChip(
                    label = "未分类",
                    selected = draft.unclassifiedOnly,
                    onClick = {
                        draft = if (draft.unclassifiedOnly) {
                            draft.copy(unclassifiedOnly = false)
                        } else {
                            draft.copy(unclassifiedOnly = true, categoryIds = emptySet())
                        }
                    }
                )
                categories.forEach { c ->
                    val selected = c.id in draft.categoryIds
                    SelectChip(
                        label = "${c.emoji} ${c.name}",
                        selected = selected,
                        onClick = {
                            draft = if (selected) {
                                draft.copy(categoryIds = draft.categoryIds - c.id)
                            } else {
                                draft.copy(categoryIds = draft.categoryIds + c.id, unclassifiedOnly = false)
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("关键词（搜商户和备注）")
            OutlinedTextField(
                value = draft.keyword,
                onValueChange = { draft = draft.copy(keyword = it) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("例如：拿铁、房租", fontSize = 13.sp, color = InkMedium) },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BrandBlue,
                    unfocusedBorderColor = Color(0xFFE3E6EB),
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent
                )
            )

            Spacer(Modifier.height(18.dp))
            SectionTitle("金额区间（元）")
            Row(verticalAlignment = Alignment.CenterVertically) {
                AmountField(
                    value = draft.amountMin,
                    placeholder = "最小",
                    modifier = Modifier.weight(1f),
                    onChange = { draft = draft.copy(amountMin = it) }
                )
                Text(text = " — ", fontSize = 14.sp, color = InkMedium)
                AmountField(
                    value = draft.amountMax,
                    placeholder = "最大",
                    modifier = Modifier.weight(1f),
                    onChange = { draft = draft.copy(amountMax = it) }
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("排序")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OrderBy.values().forEach { o ->
                    SelectChip(
                        label = o.label,
                        selected = draft.orderBy == o,
                        onClick = { draft = draft.copy(orderBy = o) }
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        draft = FilterState()
                        // 滚轮是本地状态，重置时一并归位：默认回精确档「全部」，范围档回本月1日～至今
                        preciseMode = true
                        wheelYear = null
                        wheelMonth = null
                        wheelDay = null
                        fromY = month.year; fromM = month.monthValue; fromD = 1
                        toY = null; toM = null; toD = null  // 终点 = 至今
                        followMonth = true
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("重置", color = InkMedium)
                }
                Button(
                    onClick = {
                        val result = if (preciseMode) {
                            // 应用时按当前模式写回，另一档的条件清掉 —— 两档互斥
                            draft.copy(
                                customFrom = null,
                                customTo = null,
                                precise = PreciseDate(
                                    year = wheelYear,
                                    month = wheelMonth.takeIf { wheelYear != null },
                                    day = wheelDay.takeIf { wheelYear != null && wheelMonth != null }
                                )
                            )
                        } else if (followMonth) {
                            // 滚轮一个都没动过 → 保持跟随顶栏
                            draft.copy(precise = null)
                        } else {
                            draft.copy(
                                precise = null,
                                // 「不限」在这里折算成具体日期：起点月不限 = 1/1、日不限 = 当月 1 日；
                                // 终点月不限 = 12/31、日不限 = 当月最后一天；终点年 null = 至今
                                customFrom = LocalDate.of(fromY, fromM ?: 1, if (fromM == null) 1 else fromD ?: 1),
                                customTo = toY?.let { y ->
                                    val m = toM ?: 12
                                    val d = if (toM == null) {
                                        YearMonth.of(y, 12).lengthOfMonth()
                                    } else {
                                        toD ?: YearMonth.of(y, m).lengthOfMonth()
                                    }
                                    LocalDate.of(y, m, d)
                                }
                            )
                        }
                        onApply(result)
                    },
                    modifier = Modifier.weight(2f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White)
                ) {
                    Text("应用")
                }
            }
        }
    }
}

/**
 * 范围档：两排滚轮，「从」「到」标签内联在各自滚轮左侧（不独占一行）。
 * 上排起点（年/月/日），下排终点（年/月/日）。
 * 年份顺序与精确档一致（今年 → 往年）。
 * 月/日轮首项「不限」：起点月不限 = 从 1 月 1 日起、日不限 = 从当月 1 日起；
 * 终点月不限 = 查到 12 月 31 日、日不限 = 查到那个月最后一天。
 * 联动：起点月不限 → 起点日禁用；终点年「至今」→ 终点月/日禁用；终点月不限 → 终点日禁用。
 * 从「至今」滚到具体年份时回落为整年（月/日显示「不限」，可继续微调）
 */
@Composable
private fun RangeWheels(
    fromY: Int, fromM: Int?, fromD: Int?,
    toY: Int?, toM: Int?, toD: Int?,
    onFromY: (Int) -> Unit,
    onFromM: (Int?) -> Unit,
    onFromD: (Int?) -> Unit,
    onToY: (Int?) -> Unit,
    onToM: (Int?) -> Unit,
    onToD: (Int?) -> Unit
) {
    val now = LocalDate.now()
    // 今年 → 往年：与精确档的年轮顺序保持一致
    val years = (now.year downTo now.year - 6).toList()
    val fromDayMax = if (fromM != null) YearMonth.of(fromY, fromM).lengthOfMonth() else 31
    val toDayMax = if (toY != null && toM != null) YearMonth.of(toY, toM).lengthOfMonth() else 31
    Column {
        // 「从」「到」标签内联在滚轮左侧，不独占一行 —— 单个选择器压成一排，
        // 范围查询正好两排、精确一排，面板不至于被时间区撑得太高
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = "从", fontSize = 12.sp, color = InkMedium)
            Spacer(Modifier.width(6.dp))
            WheelPicker(
                values = years.map { "${it}年" },
                selectedIndex = years.indexOf(fromY).coerceAtLeast(0),
                modifier = Modifier.weight(1f),
                onSelected = { onFromY(years[it]) }
            )
            WheelPicker(
                values = listOf("不限") + (1..12).map { "${it}月" },
                selectedIndex = if (fromM == null) 0 else fromM,
                modifier = Modifier.weight(1f),
                onSelected = { i -> onFromM(if (i == 0) null else i) }
            )
            WheelPicker(
                values = listOf("不限") + (1..fromDayMax).map { "${it}日" },
                selectedIndex = if (fromD == null) 0 else fromD.coerceAtMost(fromDayMax),
                enabled = fromM != null,
                modifier = Modifier.weight(1f),
                onSelected = { i -> onFromD(if (i == 0) null else i) }
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = "到", fontSize = 12.sp, color = InkMedium)
            Spacer(Modifier.width(6.dp))
            WheelPicker(
                values = listOf("至今") + years.map { "${it}年" },
                selectedIndex = if (toY == null) 0 else years.indexOf(toY).coerceAtLeast(0) + 1,
                modifier = Modifier.weight(1f),
                onSelected = { i -> onToY(if (i == 0) null else years[i - 1]) }
            )
            WheelPicker(
                values = listOf("不限") + (1..12).map { "${it}月" },
                selectedIndex = if (toM == null) 0 else toM,
                enabled = toY != null,
                modifier = Modifier.weight(1f),
                onSelected = { i -> onToM(if (i == 0) null else i) }
            )
            WheelPicker(
                values = listOf("不限") + (1..toDayMax).map { "${it}日" },
                selectedIndex = if (toD == null) 0 else toD.coerceAtMost(toDayMax),
                enabled = toY != null && toM != null,
                modifier = Modifier.weight(1f),
                onSelected = { i -> onToD(if (i == 0) null else i) }
            )
        }
    }
}

/**
 * 精确档的三个滚轮：年（可「全部」）/ 月（可「不限」=整年）/ 日（可「不限」=整月）。
 * 联动关系：年=全部 → 月/日禁用；月=不限 → 日禁用
 */
@Composable
private fun PreciseWheels(
    year: Int?,
    month: Int?,
    day: Int?,
    onYear: (Int?) -> Unit,
    onMonth: (Int?) -> Unit,
    onDay: (Int?) -> Unit
) {
    val now = LocalDate.now()
    // 全部 → 今年 → 往年：查最近年份的滚动距离最短，符合记账场景的使用频率
    val years = (now.year downTo now.year - 6).toList()
    val dayMax = if (year != null && month != null) {
        YearMonth.of(year, month).lengthOfMonth()
    } else 31

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WheelPicker(
            values = listOf("全部") + years.map { "${it}年" },
            selectedIndex = if (year == null) 0 else years.indexOf(year) + 1,
            modifier = Modifier.weight(1f),
            onSelected = { i -> onYear(if (i == 0) null else years[i - 1]) }
        )
        WheelPicker(
            values = listOf("不限") + (1..12).map { "${it}月" },
            selectedIndex = if (month == null) 0 else month,
            enabled = year != null,
            modifier = Modifier.weight(1f),
            onSelected = { i -> onMonth(if (i == 0) null else i) }
        )
        WheelPicker(
            values = listOf("不限") + (1..dayMax).map { "${it}日" },
            selectedIndex = if (day == null) 0 else day.coerceAtMost(dayMax),
            enabled = year != null && month != null,
            modifier = Modifier.weight(1f),
            onSelected = { i -> onDay(if (i == 0) null else i) }
        )
    }
}

private val WheelItemHeight = 38.dp
private val WheelPaddingItems = 0  // 视口正好一项高：只显示选中的那一行，上下不露出其他项

/**
 * 滚轮选择器：LazyColumn + snap 惯性，停住时中央项即选中项。
 * 视口正好一项高（WheelPaddingItems = 0）：只显示选中的那一行，
 * 上下不露出相邻项；首尾项贴住视口时同样居中，无需占位补偿
 */
@Composable
private fun WheelPicker(
    values: List<String>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSelected: (Int) -> Unit
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (selectedIndex).coerceIn(0, values.size - 1)
    )
    val flingBehavior = rememberSnapFlingBehavior(listState)

    // 停住时中央项 = 选中项（列表 index 比真实 index 大 WheelPaddingItems，因为补了占位）
    val centeredIndex by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo
                .minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - center) }
                ?.index
        }
    }
    LaunchedEffect(centeredIndex) {
        val listIdx = centeredIndex ?: return@LaunchedEffect
        val valueIdx = listIdx - WheelPaddingItems
        if (enabled && valueIdx != selectedIndex && valueIdx in values.indices) {
            onSelected(valueIdx)
        }
    }

    // 外部 selectedIndex 变化（切月天数收缩/重置）→ 滚回对应位置
    LaunchedEffect(selectedIndex) {
        val target = selectedIndex.coerceIn(0, values.size - 1)
        if (!listState.isScrollInProgress && listState.firstVisibleItemIndex != target) {
            listState.scrollToItem(target)
        }
    }

    Box(
        modifier = modifier
            .height(WheelItemHeight * (WheelPaddingItems * 2 + 1))
            .alpha(if (enabled) 1f else 0.4f),
        contentAlignment = Alignment.Center
    ) {
        // 中央高亮条
        Box(
            Modifier
                .fillMaxWidth()
                .height(WheelItemHeight)
                .background(BrandBlueLight, RoundedCornerShape(8.dp))
        )
        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            horizontalAlignment = Alignment.CenterHorizontally,
            userScrollEnabled = enabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            items(values.size + WheelPaddingItems * 2) { listIdx ->
                val valueIdx = listIdx - WheelPaddingItems
                Box(Modifier.height(WheelItemHeight), contentAlignment = Alignment.Center) {
                    Text(
                        text = values.getOrNull(valueIdx) ?: "",
                        fontSize = if (valueIdx == selectedIndex) 15.sp else 13.sp,
                        fontWeight = if (valueIdx == selectedIndex) FontWeight.Medium else FontWeight.Normal,
                        color = if (valueIdx == selectedIndex) BrandBlue else InkMedium
                    )
                }
            }
        }
    }
}

/**
 * Material3 DatePicker 的 selection 毫秒值按 UTC 算「当天 0 点」，
 * 用系统时区换算会偏一天（东八区下前一天 16:00），两端必须成对用同一口径
 */
private fun LocalDate.atStartOfDayUtcMillis(): Long =
    atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toLocalDateUtc(): LocalDate =
    java.time.Instant.ofEpochMilli(this).atZone(java.time.ZoneOffset.UTC).toLocalDate()

@Composable
private fun SectionTitle(text: String) {
    Text(text = text, fontSize = 12.sp, color = InkMedium)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) BrandBlueLight else PageBg)
            .border(1.dp, if (selected) BrandBlue else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = if (selected) BrandBlue else InkStrong
        )
    }
}

@Composable
private fun AmountField(
    value: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            // 只允许数字和一个小数点，最多两位小数。在这里拦住，
            // 免得筛出「金额 ≥ 28.999」这种永远不会命中的条件
            if (input.isEmpty() || Regex("^\\d{0,9}(\\.\\d{0,2})?$").matches(input)) {
                onChange(input)
            }
        },
        modifier = modifier,
        singleLine = true,
        placeholder = { Text(placeholder, fontSize = 13.sp, color = InkMedium) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = BrandBlue,
            unfocusedBorderColor = Color(0xFFE3E6EB),
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent
        )
    )
}

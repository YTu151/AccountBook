package com.ytq.accountBook.ui.records

import com.ytq.accountBook.data.query.OrderBy
import com.ytq.accountBook.data.query.QueryEngine
import com.ytq.accountBook.data.query.QuerySpec
import com.ytq.accountBook.data.query.TimePreset
import java.time.LocalDate
import java.time.YearMonth

/**
 * 精确定位档：年必选（可滑到「全部」），月/日可空（滚轮滑到「不限」）。
 *
 * 语义由留空层级决定，和口语「查 2026 年的账」完全对齐：
 * - 年=全部 → 查全部时间（月/日滚轮禁用）
 * - 只选年 → 查那一整年
 * - 年+月 → 查那个月
 * - 年+月+日 → 查那一天
 * - 日可以单独留空，但**不能脱离月单独选日**（构建方 UI 保证，这里再防御一次）
 */
data class PreciseDate(
    /** null = 全部（不限时间） */
    val year: Int?,
    val month: Int?,
    val day: Int?
)

/**
 * 明细页上「除时间以外」的筛选条件。
 *
 * 时间有三种来源，优先级从高到低：[precise] > customFrom/customTo > 顶栏月份。
 * 自定义入口和顶栏翻月互斥：顶栏翻月会把这里清回 null（见 RecordsViewModel），
 * 永远不会出现「顶栏 12 月、条件查 10 月」的暗默组合
 */
data class FilterState(
    val categoryIds: Set<Long> = emptySet(),
    val keyword: String = "",
    /** 输入的是「元」字符串，转成「分」在 toSpec 里做，避免边输入边解析 */
    val amountMin: String = "",
    val amountMax: String = "",
    val orderBy: OrderBy = OrderBy.TIME_DESC,
    /** 只看待确认。从明细页那条红色横条点进来时会带上 */
    val pendingOnly: Boolean = false,
    /**
     * 只看未分类。从统计页点「未分类」那一行进来时会带上。
     * 它是**独立的一维**，不能塞进 categoryIds —— 未分类的 categoryId 是 null，
     * 塞进 Set<Long> 里就变成了「筛 0 号分类」，一条都查不出来
     */
    val unclassifiedOnly: Boolean = false,
    /**
     * 滑动范围档：起点必选、终点可空（= 至今，结束日期动态取今天）。
     * 两个都 null 表示没启用这一档
     */
    val customFrom: LocalDate? = null,
    val customTo: LocalDate? = null,
    /** 精确定位档，null = 未启用。和滑动范围档互斥，应用时由 UI 按当前模式清另一个 */
    val precise: PreciseDate? = null
) {
    val hasAny: Boolean
        get() = categoryIds.isNotEmpty() || keyword.isNotBlank() || pendingOnly ||
            unclassifiedOnly || amountMin.isNotBlank() || amountMax.isNotBlank() ||
            orderBy != OrderBy.TIME_DESC || customFrom != null ||
            customTo != null || precise != null

    fun toSpec(month: YearMonth): QuerySpec {
        // 精确档选了「全部」年 → 查全部时间，其余条件（分类/关键词/金额）照常生效
        if (precise?.year == null && precise != null) {
            return QuerySpec(
                preset = TimePreset.ALL,
                categoryIds = categoryIds,
                pendingOnly = pendingOnly,
                unclassifiedOnly = unclassifiedOnly,
                keyword = keyword.trim(),
                amountMinCents = QueryEngine.parseYuanToCents(amountMin),
                amountMaxCents = QueryEngine.parseYuanToCents(amountMax),
                orderBy = orderBy
            )
        }
        // 精确档 > 滑动范围 > 顶栏月份
        val preciseRange = preciseRangeOrNull()
        val useCustom = preciseRange == null && (customFrom != null || customTo != null)
        return QuerySpec(
            preset = TimePreset.CUSTOM,
            customFrom = preciseRange?.first
                ?: if (useCustom) customFrom else month.atDay(1),
            customTo = preciseRange?.second
                ?: if (useCustom) customTo else month.atEndOfMonth(),
            categoryIds = categoryIds,
            pendingOnly = pendingOnly,
            unclassifiedOnly = unclassifiedOnly,
            keyword = keyword.trim(),
            amountMinCents = QueryEngine.parseYuanToCents(amountMin),
            amountMaxCents = QueryEngine.parseYuanToCents(amountMax),
            orderBy = orderBy
        )
    }

    /**
     * 精确档换算成闭区间（「全部」年不在此列，见 toSpec）。
     * 非法组合（如 2 月 30 日）返回 null 而不是抛异常 ——
     * toSpec 在 ViewModel 的流里跑，抛了会崩掉整个明细页
     */
    fun preciseRangeOrNull(): Pair<LocalDate, LocalDate>? {
        val p = precise ?: return null
        val y = p.year ?: return null
        return runCatching {
            val from: LocalDate
            val to: LocalDate
            if (p.month == null) {
                // 没填月（和日）→ 查那年：1 月 1 日 ～ 12 月 31 日
                from = LocalDate.of(y, 1, 1)
                to = LocalDate.of(y, 12, 31)
            } else {
                from = LocalDate.of(y, p.month, p.day ?: 1)
                to = if (p.day == null) {
                    // 没填日 → 查那个月
                    YearMonth.of(y, p.month).atEndOfMonth()
                } else {
                    from
                }
            }
            if (to.isBefore(from)) null else from to to
        }.getOrNull()
    }
}

/**
 * 顶栏中间的时间标签：有自定义时间就跟着显示（「2026年10月」「12月1日～至今」「全部」），
 * 没有则返回 null（顶栏显示当前月份，走月份导航）。
 * 筛了 10 月顶栏还写着 12 月，用户会以为筛选没生效 —— 标签必须跟着查询走
 */
fun FilterState.topTimeLabel(): String? = when {
    precise != null -> when {
        precise.year == null -> "全部"
        precise.month == null -> "${precise.year}年"
        precise.day == null -> "${precise.year}年${precise.month}月"
        else -> "${precise.year}年${precise.month}月${precise.day}日"
    }
    customFrom != null && customTo != null -> {
        val lo = minOf(customFrom, customTo)
        val hi = maxOf(customFrom, customTo)
        if (lo.year == hi.year) {
            "${lo.monthValue}月${lo.dayOfMonth}日～${hi.monthValue}月${hi.dayOfMonth}日"
        } else {
            "${lo.year}年${lo.monthValue}月${lo.dayOfMonth}日～${hi.year}年${hi.monthValue}月${hi.dayOfMonth}日"
        }
    }
    customFrom != null -> "${customFrom.monthValue}月${customFrom.dayOfMonth}日～至今"
    customTo != null -> "～${customTo.monthValue}月${customTo.dayOfMonth}日"
    else -> null
}

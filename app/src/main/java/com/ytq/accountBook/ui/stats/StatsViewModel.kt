package com.ytq.accountBook.ui.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.query.QueryEngine
import com.ytq.accountBook.data.query.QueryResult
import com.ytq.accountBook.data.query.QuerySpec
import com.ytq.accountBook.data.query.StatsCalc
import com.ytq.accountBook.data.query.TimePreset
import com.ytq.accountBook.ui.util.Dates
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * 统计的时间粒度。周是「周一～周日」的自然周，年按自然年。
 */
enum class StatsPeriod { MONTH, WEEK, YEAR }

/**
 * 趋势柱的统一形状。月/周/年三种桶在进界面之前都折成这个，
 * 界面只画柱子和标签，不关心下面是哪一种粒度。
 */
data class TrendUi(
    /** 柱下方的短标签："11月" / "12.8" / "2025" */
    val label: String,
    /** 空态提示里的完整说法："11月" / "12月8日那周" / "2025年" */
    val desc: String,
    val cents: Long,
    /** 还在进行中的周期：数据不完整，柱画半透明 */
    val partial: Boolean
)

data class StatsUiState(
    val period: StatsPeriod = StatsPeriod.MONTH,
    /** 月档锚点。界面钻取明细页也用它的年月 */
    val month: YearMonth = YearMonth.now(),
    /** 周档锚点：该周的周一 */
    val weekStart: LocalDate = LocalDate.now().with(DayOfWeek.MONDAY),
    /** 年档锚点 */
    val year: Int = LocalDate.now().year,
    /** 顶栏标题："2026年12月" / "本周" / "12月8日～12月14日" / "2026年" */
    val periodLabel: String = "",
    /** 概览卡标题词："本月" / "上周" / "12月" / "2026年" */
    val overviewWord: String = "",
    /** 排行退款行的词："本月" / "该周" / "本年" */
    val periodWord: String = "",
    /** 环比基期没数据时的说法："上月无记录" / "上周无记录" / "去年无记录" */
    val baseEmptyWord: String = "",
    /** 趋势卡标题："近 6 个月" / "近 6 周" / "近 6 年" */
    val trendHead: String = "",
    /** 趋势图下方的半透明柱说明。不在当前周期时为 null */
    val progressNote: String? = null,
    val result: QueryResult = QueryResult.EMPTY,
    val slices: List<StatsCalc.Slice> = emptyList(),
    val rankRows: List<StatsCalc.RankRow> = emptyList(),
    val trend: List<TrendUi> = emptyList(),
    val comparison: StatsCalc.Comparison? = null,
    /** 看的是不是「当下」这个周期。决定趋势末柱是否半透明、环比文案怎么写 */
    val isCurrentPeriod: Boolean = true,
    val loading: Boolean = true
) {
    val isEmpty: Boolean get() = result.count == 0

    /** 有记录但正负相抵到 0 或以下。此时不画环，直说「净支出 ¥0」 */
    val isNullified: Boolean get() = !isEmpty && result.totalCents <= 0L
}

private data class Inputs(
    val period: StatsPeriod,
    val month: YearMonth,
    val weekStart: LocalDate,
    val year: Int
)

/**
 * 统计页有自己的时间状态（粒度 + 各粒度锚点），**不跟随明细页的筛选器**。
 * 你可能正在明细页筛「上个月 + 餐饮」，统计页跟着变，你会以为统计坏了。
 * 但两页共用 [QueryEngine]，时间过滤逻辑只有一处（技术方案 7.7）。
 */
class StatsViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository

    private val _period = MutableStateFlow(StatsPeriod.MONTH)
    private val _month = MutableStateFlow(YearMonth.now())
    private val _weekStart = MutableStateFlow(LocalDate.now().with(DayOfWeek.MONDAY))
    private val _year = MutableStateFlow(LocalDate.now().year)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<StatsUiState> = combine(
        _period, _month, _weekStart, _year
    ) { period, month, weekStart, year ->
        Inputs(period, month, weekStart, year)
    }
        .mapLatest { load(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StatsUiState()
        )

    private suspend fun load(input: Inputs): StatsUiState {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        fun start(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()

        // 每种粒度算四样东西：数据窗口（趋势+环比+当前区间一次查完）、
        // 当前区间、环比基期区间、趋势桶锚点。三档结构对齐，下面写起来就不用分支嵌套
        val isCurrent: Boolean
        val windowStart: LocalDate
        val windowEnd: LocalDate   // 开区间
        val rangeFrom: LocalDate
        val rangeTo: LocalDate     // 闭区间
        val baseFrom: LocalDate
        val baseTo: LocalDate      // 闭区间
        val comparisonLabel: String

        when (input.period) {
            StatsPeriod.MONTH -> {
                val m = input.month
                val nowMonth = YearMonth.from(today)
                isCurrent = m == nowMonth
                windowStart = m.atDay(1).minusMonths(5L)
                windowEnd = maxOf(m.plusMonths(1).atDay(1), today.plusDays(1))
                rangeFrom = m.atDay(1)
                rangeTo = m.atEndOfMonth()
                val last = m.minusMonths(1L)
                baseFrom = last.atDay(1)
                // 当月没过完：1 日～今天 对上月 1 日～上月同一天。
                // 拿 3 天比上月整月，图会说「下降 88%」，那不是数据问题，是口径骗人
                baseTo = if (isCurrent) {
                    last.atDay(minOf(today.dayOfMonth, last.lengthOfMonth()))
                } else {
                    last.atEndOfMonth()
                }
                comparisonLabel = if (isCurrent) "较上月同期" else "较 ${last.monthValue} 月"
            }

            StatsPeriod.WEEK -> {
                val ws = input.weekStart
                val curWs = today.with(DayOfWeek.MONDAY)
                isCurrent = ws == curWs
                windowStart = ws.minusWeeks(5)
                windowEnd = maxOf(ws.plusDays(7), today.plusDays(1))
                rangeFrom = ws
                rangeTo = ws.plusDays(6)
                val last = ws.minusWeeks(1)
                baseFrom = last
                // 本周只过了几天，就只比上周的前几天 —— 同月「同期」的周版
                baseTo = if (isCurrent) {
                    last.plusDays(ChronoUnit.DAYS.between(ws, today))
                } else {
                    last.plusDays(6)
                }
                comparisonLabel = if (isCurrent) "较上周同期" else "较上周"
            }

            StatsPeriod.YEAR -> {
                val y = input.year
                isCurrent = y == today.year
                windowStart = LocalDate.of(y - 5, 1, 1)
                windowEnd = maxOf(LocalDate.of(y + 1, 1, 1), today.plusDays(1))
                rangeFrom = LocalDate.of(y, 1, 1)
                rangeTo = LocalDate.of(y, 12, 31)
                val last = y - 1
                baseFrom = LocalDate.of(last, 1, 1)
                // 按天数偏移对齐：今年过了 200 天就比去年前 200 天，避开 2 月 29 这类不存在日期
                baseTo = if (isCurrent) {
                    LocalDate.of(last, 1, 1)
                        .plusDays(ChronoUnit.DAYS.between(LocalDate.of(y, 1, 1), today))
                } else {
                    LocalDate.of(last, 12, 31)
                }
                comparisonLabel = if (isCurrent) "较去年同期" else "较 $last 年"
            }
        }

        val rows = repo.listRecordsInWindow(start(windowStart), start(windowEnd))
        val categories = repo.categoriesOnce()

        val result = QueryEngine.execute(
            QuerySpec(
                preset = TimePreset.CUSTOM,
                customFrom = rangeFrom,
                customTo = rangeTo
            ),
            rows,
            categories
        )

        // 看的是未来的周期时环比没有意义（同老规则「未来月不给环比」）
        val isFuture = when (input.period) {
            StatsPeriod.MONTH -> input.month > YearMonth.from(today)
            StatsPeriod.WEEK -> input.weekStart > today.with(DayOfWeek.MONDAY)
            StatsPeriod.YEAR -> input.year > today.year
        }
        val comparison = if (isFuture) {
            null
        } else {
            val baseTotal = QueryEngine.execute(
                QuerySpec(preset = TimePreset.CUSTOM, customFrom = baseFrom, customTo = baseTo),
                rows,
                categories
            ).totalCents
            StatsCalc.comparison(
                current = result.totalCents,
                base = baseTotal,
                label = comparisonLabel
            )
        }

        val trend: List<TrendUi> = when (input.period) {
            StatsPeriod.MONTH -> StatsCalc.trend(
                months = (0..5).map { input.month.minusMonths((5 - it).toLong()) },
                rows = rows
            ).map {
                TrendUi("${it.month}月", "${it.month}月", it.totalCents, it.partial)
            }

            StatsPeriod.WEEK -> StatsCalc.trendWeeks(
                weekStarts = (5 downTo 0).map { input.weekStart.minusWeeks(it.toLong()) },
                rows = rows
            ).map {
                TrendUi("${it.weekStart.monthValue}.${it.weekStart.dayOfMonth}",
                    "${Dates.monthDay(it.weekStart)}那周", it.totalCents, it.partial)
            }

            StatsPeriod.YEAR -> StatsCalc.trendYears(
                years = (0..5).map { input.year - (5 - it) },
                rows = rows
            ).map {
                TrendUi("${it.year}", "${it.year}年", it.totalCents, it.partial)
            }
        }

        val lastWeekStart = today.with(DayOfWeek.MONDAY).minusWeeks(1)
        val periodLabel = when (input.period) {
            StatsPeriod.MONTH -> Dates.yearMonth(input.month.year, input.month.monthValue)
            StatsPeriod.WEEK -> when {
                isCurrent -> "本周"
                input.weekStart == lastWeekStart -> "上周"
                else -> {
                    val we = input.weekStart.plusDays(6)
                    if (input.weekStart.year == we.year) {
                        "${Dates.monthDay(input.weekStart)}～${Dates.monthDay(we)}"
                    } else {
                        "${input.weekStart.year}年${Dates.monthDay(input.weekStart)}～" +
                            "${we.year}年${Dates.monthDay(we)}"
                    }
                }
            }
            StatsPeriod.YEAR -> "${input.year}年"
        }
        val overviewWord = when (input.period) {
            StatsPeriod.MONTH -> if (isCurrent) "本月" else "${input.month.monthValue}月"
            StatsPeriod.WEEK -> when {
                isCurrent -> "本周"
                input.weekStart == lastWeekStart -> "上周"
                else -> {
                    val we = input.weekStart.plusDays(6)
                    "${input.weekStart.monthValue}.${input.weekStart.dayOfMonth}" +
                        "～${we.monthValue}.${we.dayOfMonth}"
                }
            }
            StatsPeriod.YEAR -> "${input.year}年"
        }

        return StatsUiState(
            period = input.period,
            month = input.month,
            weekStart = input.weekStart,
            year = input.year,
            periodLabel = periodLabel,
            overviewWord = overviewWord,
            periodWord = when (input.period) {
                StatsPeriod.MONTH -> if (isCurrent) "本月" else "${input.month.monthValue}月"
                StatsPeriod.WEEK -> if (isCurrent) "本周" else "该周"
                StatsPeriod.YEAR -> if (isCurrent) "本年" else "该年"
            },
            baseEmptyWord = when (input.period) {
                StatsPeriod.MONTH -> "上月无记录"
                StatsPeriod.WEEK -> "上周无记录"
                StatsPeriod.YEAR -> "去年无记录"
            },
            trendHead = when (input.period) {
                StatsPeriod.MONTH -> "近 6 个月"
                StatsPeriod.WEEK -> "近 6 周"
                StatsPeriod.YEAR -> "近 6 年"
            },
            progressNote = if (!isCurrent) null else when (input.period) {
                StatsPeriod.MONTH ->
                    "${input.month.monthValue}月还没过完（截至 ${today.dayOfMonth} 日），" +
                        "最后一根柱偏低是正常的"
                StatsPeriod.WEEK ->
                    "这周还没过完，最后一根柱偏低是正常的"
                StatsPeriod.YEAR ->
                    "${input.year}年还没过完（截至 ${today.monthValue}月${today.dayOfMonth}日），" +
                        "最后一根柱偏低是正常的"
            },
            result = result,
            slices = StatsCalc.slices(result.byCategory),
            rankRows = StatsCalc.rankRows(result.byCategory),
            trend = trend,
            comparison = comparison,
            isCurrentPeriod = isCurrent,
            loading = false
        )
    }

    fun selectPeriod(period: StatsPeriod) {
        _period.value = period
    }

    fun prevPeriod() = step(-1L)

    fun nextPeriod() = step(1L)

    private fun step(delta: Long) {
        when (_period.value) {
            StatsPeriod.MONTH -> _month.value = _month.value.plusMonths(delta)
            StatsPeriod.WEEK -> _weekStart.value = _weekStart.value.plusWeeks(delta)
            StatsPeriod.YEAR -> _year.value = _year.value + delta.toInt()
        }
    }

    fun backToCurrent() {
        when (_period.value) {
            StatsPeriod.MONTH -> _month.value = YearMonth.now()
            StatsPeriod.WEEK -> _weekStart.value = LocalDate.now().with(DayOfWeek.MONDAY)
            StatsPeriod.YEAR -> _year.value = LocalDate.now().year
        }
    }

    /** 点趋势柱第 index 根（0 = 最早）→ 切到那个周期 */
    fun selectTrend(index: Int) {
        when (_period.value) {
            StatsPeriod.MONTH -> _month.value = _month.value.minusMonths((5 - index).toLong())
            StatsPeriod.WEEK -> _weekStart.value = _weekStart.value.plusWeeks((index - 5).toLong())
            StatsPeriod.YEAR -> _year.value -= (5 - index)
        }
    }
}

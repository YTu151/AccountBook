package com.ytq.accountBook.ui.records

import com.ytq.accountBook.data.query.TimePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * 时间三档语义的换算测试：精确定位（年/月/日留空层级）、滑动范围（含「至今」）、顶栏月份兜底。
 * 这些规则直接决定用户看到哪个月的账，错了就是「数据丢了」级别的 bug
 */
class FilterStateTest {

    private val month = YearMonth.of(2026, 12)

    // ── 精确定位 ──────────────────────────────────────────────

    @Test
    fun `精确档 - 只选年 - 查那一整年`() {
        val spec = FilterState(precise = PreciseDate(2025, null, null)).toSpec(month)
        assertEquals(TimePreset.CUSTOM, spec.preset)
        assertEquals(LocalDate.of(2025, 1, 1), spec.customFrom)
        assertEquals(LocalDate.of(2025, 12, 31), spec.customTo)
    }

    @Test
    fun `精确档 - 年加月 - 查那个月`() {
        val spec = FilterState(precise = PreciseDate(2025, 2, null)).toSpec(month)
        assertEquals(LocalDate.of(2025, 2, 1), spec.customFrom)
        assertEquals(LocalDate.of(2025, 2, 28), spec.customTo) // 平月
    }

    @Test
    fun `精确档 - 年月日齐 - 查那一天`() {
        val spec = FilterState(precise = PreciseDate(2025, 2, 14)).toSpec(month)
        assertEquals(LocalDate.of(2025, 2, 14), spec.customFrom)
        assertEquals(LocalDate.of(2025, 2, 14), spec.customTo)
    }

    @Test
    fun `精确档 - 年为全部 - 查全部时间`() {
        val spec = FilterState(precise = PreciseDate(null, null, null)).toSpec(month)
        assertEquals(TimePreset.ALL, spec.preset)
        assertNull(spec.customFrom)
        assertNull(spec.customTo)
    }

    @Test
    fun `精确档 - 闰年二月整月到29号`() {
        val spec = FilterState(precise = PreciseDate(2024, 2, null)).toSpec(month)
        assertEquals(LocalDate.of(2024, 2, 29), spec.customTo)
    }

    @Test
    fun `精确档 - 非法日期如2月30日 - 返回null不抛异常`() {
        val f = FilterState(precise = PreciseDate(2025, 2, 30))
        assertNull(f.preciseRangeOrNull())
    }

    @Test
    fun `精确档 - 日脱离月单独选 - 防御性地当整月处理`() {
        val spec = FilterState(precise = PreciseDate(2025, 3, 14)).toSpec(month)
        assertEquals(LocalDate.of(2025, 3, 14), spec.customFrom)
    }

    // ── 滑动范围（含「至今」）────────────────────────────────

    @Test
    fun `滑动范围 - 起止都有 - 按范围查`() {
        val spec = FilterState(
            customFrom = LocalDate.of(2026, 12, 1),
            customTo = LocalDate.of(2026, 12, 15)
        ).toSpec(month)
        assertEquals(LocalDate.of(2026, 12, 1), spec.customFrom)
        assertEquals(LocalDate.of(2026, 12, 15), spec.customTo)
    }

    @Test
    fun `滑动范围 - 终点空 - 至今（customTo 保持 null 由引擎取今天）`() {
        val spec = FilterState(customFrom = LocalDate.of(2026, 12, 1)).toSpec(month)
        assertEquals(LocalDate.of(2026, 12, 1), spec.customFrom)
        assertNull(spec.customTo)
    }

    // ── 优先级与互斥 ─────────────────────────────────────────

    @Test
    fun `精确档优先于滑动范围`() {
        val spec = FilterState(
            customFrom = LocalDate.of(2026, 1, 1),
            customTo = LocalDate.of(2026, 1, 31),
            precise = PreciseDate(2025, 5, null)
        ).toSpec(month)
        assertEquals(LocalDate.of(2025, 5, 1), spec.customFrom)
        assertEquals(LocalDate.of(2025, 5, 31), spec.customTo)
    }

    @Test
    fun `都没有自定义时间 - 跟随顶栏月份`() {
        val spec = FilterState().toSpec(month)
        assertEquals(month.atDay(1), spec.customFrom)
        assertEquals(month.atEndOfMonth(), spec.customTo)
    }

    @Test
    fun `hasAny - 时间三档和未分类都会点亮蓝点`() {
        assertFalse(FilterState().hasAny)
        assertTrue(FilterState(precise = PreciseDate(2026, null, null)).hasAny)
        assertTrue(FilterState(customFrom = LocalDate.of(2026, 12, 1)).hasAny)
        assertTrue(FilterState(unclassifiedOnly = true).hasAny)
    }
}

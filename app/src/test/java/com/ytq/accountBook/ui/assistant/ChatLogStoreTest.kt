package com.ytq.accountBook.ui.assistant

import com.ytq.accountBook.data.assistant.AssistantEngine
import com.ytq.accountBook.data.query.OrderBy
import com.ytq.accountBook.data.query.QueryResult
import com.ytq.accountBook.data.query.QuerySpec
import com.ytq.accountBook.data.query.TimePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 对话流持久化的往返测试。org.json 走测试真实现（build.gradle.kts testImplementation）。
 */
class ChatLogStoreTest {

    private fun result(total: Long = 503140L, count: Int = 32, days: Int = 31, range: String = "2026年12月") =
        QueryResult(emptyList(), total, count, emptyList(), range, 0, days)

    @Test
    fun `数字卡往返 - 汇总快照保留 恢复后 records 为空`() {
        val spec = QuerySpec(preset = TimePreset.THIS_MONTH)
        val answer = AssistantEngine.AssistantAnswer.Answer(
            spec = spec,
            result = result(),
            explain = "本月日均比上月低了些",
            conditionText = "2026年12月"
        )
        val items = listOf<ChatItem>(ChatItem.User("本月总额"), ChatItem.Answer(answer))
        val back = ChatLogStore.fromJson(ChatLogStore.toJson(items, emptyList()))!!.first

        val user = back[0] as ChatItem.User
        assertEquals("本月总额", user.text)
        val restored = (back[1] as ChatItem.Answer).answer
        assertEquals(503140L, restored.result.totalCents)
        assertEquals(32, restored.result.count)
        assertEquals(31, restored.result.daysSpanned)
        assertEquals("2026年12月", restored.result.rangeLabel)
        assertEquals(16230L, restored.result.avgPerDayCents)
        assertTrue(restored.result.records.isEmpty())
        assertEquals(TimePreset.THIS_MONTH, restored.spec.preset)
        assertEquals("本月日均比上月低了些", restored.explain)
        assertEquals("2026年12月", restored.conditionText)
    }

    @Test
    fun `自定义条件的 spec 往返 - 日期金额分类全保真`() {
        val spec = QuerySpec(
            preset = TimePreset.CUSTOM,
            customFrom = LocalDate.of(2026, 3, 1),
            customTo = LocalDate.of(2026, 3, 31),
            categoryIds = setOf(1L, 2L),
            excludeCategoryIds = setOf(9L),
            unclassifiedOnly = false,
            pendingOnly = true,
            keyword = "咖啡",
            amountMinCents = 1000L,
            amountMaxCents = 50000L,
            orderBy = OrderBy.AMOUNT_DESC
        )
        val answer = AssistantEngine.AssistantAnswer.Answer(spec, result(), "", "3月 · 咖啡")
        val back = ChatLogStore.fromJson(
            ChatLogStore.toJson(listOf(ChatItem.Answer(answer)), emptyList())
        )!!.first[0] as ChatItem.Answer

        val s = back.answer.spec
        assertEquals(TimePreset.CUSTOM, s.preset)
        assertEquals(LocalDate.of(2026, 3, 1), s.customFrom)
        assertEquals(LocalDate.of(2026, 3, 31), s.customTo)
        assertEquals(setOf(1L, 2L), s.categoryIds)
        assertEquals(setOf(9L), s.excludeCategoryIds)
        assertTrue(s.pendingOnly)
        assertEquals("咖啡", s.keyword)
        assertEquals(1000L, s.amountMinCents)
        assertEquals(50000L, s.amountMaxCents)
        assertEquals(OrderBy.AMOUNT_DESC, s.orderBy)
    }

    @Test
    fun `拒答卡往返 - code 与建议列表保真`() {
        val refusal = AssistantEngine.AssistantAnswer.Refusal(
            code = com.ytq.accountBook.data.ai.QueryPrompt.RefusalCode.OUT_OF_SCOPE,
            message = "我只管你的账本",
            suggestions = listOf("本月总额", "上月对比")
        )
        val back = ChatLogStore.fromJson(
            ChatLogStore.toJson(listOf(ChatItem.Reply(refusal)), emptyList())
        )!!.first[0] as ChatItem.Reply
        val r = back.answer as AssistantEngine.AssistantAnswer.Refusal
        assertEquals("我只管你的账本", r.message)
        assertEquals(listOf("本月总额", "上月对比"), r.suggestions)
        assertEquals(com.ytq.accountBook.data.ai.QueryPrompt.RefusalCode.OUT_OF_SCOPE, r.code)
    }

    @Test
    fun `降级与离线卡往返 - offline 无结果时保持 null`() {
        val fallback = AssistantEngine.AssistantAnswer.Fallback("咖啡", result(total = 3300, count = 2, days = 1, range = "全部"))
        val offline = AssistantEngine.AssistantAnswer.Offline("还没配 API key", null)
        val items = listOf<ChatItem>(ChatItem.Reply(fallback), ChatItem.Reply(offline))
        val back = ChatLogStore.fromJson(ChatLogStore.toJson(items, emptyList()))!!.first

        val f = (back[0] as ChatItem.Reply).answer as AssistantEngine.AssistantAnswer.Fallback
        assertEquals("咖啡", f.keyword)
        assertEquals(3300L, f.result.totalCents)

        val o = (back[1] as ChatItem.Reply).answer as AssistantEngine.AssistantAnswer.Offline
        assertEquals("还没配 API key", o.message)
        assertNull(o.result)
    }

    @Test
    fun `月报卡与记忆提议卡往返`() {
        val monthly = AssistantEngine.AssistantAnswer.Monthly(result(), listOf("总额一万出头", "餐饮占四成"))
        val proposal = AssistantEngine.MemoryProposal("ALIAS", "吃饭指餐饮", "吃饭", "USER_CONFIRMED")
        val items = listOf<ChatItem>(
            ChatItem.Monthly(monthly),
            ChatItem.Proposal(proposal, confirmed = true)
        )
        val back = ChatLogStore.fromJson(ChatLogStore.toJson(items, emptyList()))!!.first

        val m = (back[0] as ChatItem.Monthly).answer
        assertEquals(listOf("总额一万出头", "餐饮占四成"), m.lines)
        assertEquals(result().totalCents, m.result.totalCents)

        val p = back[1] as ChatItem.Proposal
        assertEquals("吃饭指餐饮", p.proposal.content)
        assertEquals("ALIAS", p.proposal.kind)
        assertTrue(p.confirmed)
    }

    @Test
    fun `上文 history 往返 - 最多保 5 条`() {
        val history = (1..7).map { AssistantEngine.HistoryTurn("问题$it", "条件$it") }
        val back = ChatLogStore.fromJson(ChatLogStore.toJson(emptyList(), history))!!.second
        assertEquals(5, back.size)
        assertEquals("问题3", back[0].question)
        assertEquals("条件7", back[4].conditionText)
    }

    @Test
    fun `超过 30 条恢复时只保最近 30 条`() {
        val items = (1..35).map { ChatItem.User("q$it") as ChatItem }
        val back = ChatLogStore.fromJson(ChatLogStore.toJson(items, emptyList()))!!.first
        assertEquals(ChatLogStore.MAX_ITEMS, back.size)
        assertEquals("q6", (back.first() as ChatItem.User).text)
        assertEquals("q35", (back.last() as ChatItem.User).text)
    }

    @Test
    fun `整段坏 JSON 返回 null 而不是崩`() {
        assertNull(ChatLogStore.fromJson("not json at all"))
        assertNull(ChatLogStore.fromJson("{}"))
        assertNull(ChatLogStore.fromJson("{\"items\": \"broken\"}"))
    }

    @Test
    fun `单条坏数据只丢自己 其余照常恢复`() {
        // 直接构造一个含坏条目的 JSON（code 不认识、类型未知）
        val json = """
            {"items":[
                {"t":"user","text":"好问题"},
                {"t":"unknown_type","x":1},
                {"t":"reply","kind":"refusal","code":"NOT_A_CODE","msg":"我算不出来"}
            ]}
        """.trimIndent()
        val back = ChatLogStore.fromJson(json)!!.first
        assertEquals(2, back.size)
        assertEquals("好问题", (back[0] as ChatItem.User).text)
        val r = (back[1] as ChatItem.Reply).answer as AssistantEngine.AssistantAnswer.Refusal
        // 非法 code 回落到兜底值，页面照常显示
        assertEquals(com.ytq.accountBook.data.ai.QueryPrompt.RefusalCode.OUT_OF_SCOPE, r.code)
    }
}

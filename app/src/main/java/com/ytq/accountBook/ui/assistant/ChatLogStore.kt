package com.ytq.accountBook.ui.assistant

import com.ytq.accountBook.data.AccountRepository
import com.ytq.accountBook.data.entity.AppSetting
import com.ytq.accountBook.data.ai.QueryPrompt
import com.ytq.accountBook.data.assistant.AssistantEngine
import com.ytq.accountBook.data.query.MerchantSum
import com.ytq.accountBook.data.query.OrderBy
import com.ytq.accountBook.data.query.QueryResult
import com.ytq.accountBook.data.query.QuerySpec
import com.ytq.accountBook.data.query.TimePreset
import org.json.JSONArray
import org.json.JSONObject

/**
 * 对话流的本地持久化。
 *
 * 为什么不用 Room 表：对话流是「一整条会话」，没有按条查询/修改的需求，
 * 塞表里反而要在备份恢复、排序上多操心。一个 JSON 字符串放 app_setting 就够。
 *
 * 铁律：存的是**展示快照**不是可重算状态。恢复出来的 QueryResult 只有
 * 汇总数字（total/count/days/rangeLabel），records/byCategory 给空——
 * 对话历史本来就是当时那一刻的答案，账本后来变了它也不该跟着变。
 *
 * 纯函数 [toJson]/[fromJson] 可单测（org.json 有测试真实现）。
 * 解析全程容错：坏一个条目丢一个条目，坏整个 JSON 就当没存过 ——
 * 对话记录丢了无所谓，绝不能因为它崩掉页面。
 */
object ChatLogStore {

    const val KEY = "assistant_chat_log"

    /** 持久化上限。30 条 ≈ 15 轮问答，滚动再往上翻也该自己清了 */
    const val MAX_ITEMS = 30

    // ── 存取 ─────────────────────────────────────────────────────

    suspend fun save(repo: AccountRepository, items: List<ChatItem>, history: List<AssistantEngine.HistoryTurn>) {
        val json = toJson(items, history)
        repo.settingDao.put(AppSetting(KEY, json))
    }

    suspend fun load(repo: AccountRepository): Pair<List<ChatItem>, List<AssistantEngine.HistoryTurn>> {
        val json = repo.settingDao.get(KEY) ?: return emptyResult()
        return fromJson(json) ?: emptyResult()
    }

    suspend fun clear(repo: AccountRepository) {
        repo.settingDao.remove(KEY)
    }

    private fun emptyResult() = Pair(emptyList<ChatItem>(), emptyList<AssistantEngine.HistoryTurn>())

    // ── 序列化 ───────────────────────────────────────────────────

    fun toJson(items: List<ChatItem>, history: List<AssistantEngine.HistoryTurn>): String {
        val root = JSONObject()
        val arr = JSONArray()
        items.forEach { item -> arr.put(itemJson(item)) }
        root.put("items", arr)

        val hArr = JSONArray()
        history.forEach { h ->
            hArr.put(JSONObject().put("q", h.question).put("c", h.conditionText))
        }
        root.put("history", hArr)
        return root.toString()
    }

    private fun itemJson(item: ChatItem): JSONObject {
        val o = JSONObject()
        when (item) {
            is ChatItem.User -> o.put("t", "user").put("text", item.text)

            is ChatItem.Answer -> o
                .put("t", "answer")
                .put("spec", specJson(item.answer.spec))
                .put("result", resultJson(item.answer.result))
                .put("explain", item.answer.explain)
                .put("cond", item.answer.conditionText)

            is ChatItem.Monthly -> o
                .put("t", "monthly")
                .put("result", resultJson(item.answer.result))
                .put("lines", JSONArray(item.answer.lines))

            is ChatItem.Habits -> o
                .put("t", "habits")
                .put("cond", item.answer.conditionText)
                .put("defaulted", item.answer.defaultedTime)
                .put("top", JSONArray(item.answer.top.map { m ->
                    JSONObject().put("m", m.merchant).put("n", m.count).put("c", m.totalCents)
                }))

            is ChatItem.Reply -> when (val a = item.answer) {
                is AssistantEngine.AssistantAnswer.Refusal -> o
                    .put("t", "reply").put("kind", "refusal")
                    .put("code", a.code.name)
                    .put("msg", a.message)
                    .put("sugg", JSONArray(a.suggestions))

                is AssistantEngine.AssistantAnswer.Fallback -> o
                    .put("t", "reply").put("kind", "fallback")
                    .put("kw", a.keyword)
                    .put("result", resultJson(a.result))

                is AssistantEngine.AssistantAnswer.Offline -> o
                    .put("t", "reply").put("kind", "offline")
                    .put("msg", a.message)
                    .put("result", a.result?.let { resultJson(it) } ?: JSONObject.NULL)

                // Answer/Monthly 不会装进 Reply，但 sealed 全覆盖是编译器的要求
                else -> throw IllegalStateException("impossible reply type: $a")
            }

            is ChatItem.Proposal -> o
                .put("t", "proposal")
                .put("kind", item.proposal.kind)
                .put("content", item.proposal.content)
                .put("kw", item.proposal.keywords)
                .put("src", item.proposal.source)
                .put("ok", item.confirmed)
        }
        return o
    }

    private fun specJson(s: QuerySpec): JSONObject = JSONObject()
        .put("preset", s.preset.name)
        .putOpt("from", s.customFrom?.toString() ?: JSONObject.NULL)
        .putOpt("to", s.customTo?.toString() ?: JSONObject.NULL)
        .put("cats", JSONArray(s.categoryIds.map { it.toString() }))
        .put("exCats", JSONArray(s.excludeCategoryIds.map { it.toString() }))
        .put("unclassified", s.unclassifiedOnly)
        .put("pending", s.pendingOnly)
        .put("kw", s.keyword)
        .putOpt("min", s.amountMinCents ?: JSONObject.NULL)
        .putOpt("max", s.amountMaxCents ?: JSONObject.NULL)
        .put("order", s.orderBy.name)

    /** 恢复用的快照：只留展示需要的四个字段 */
    private fun resultJson(r: QueryResult): JSONObject = JSONObject()
        .put("total", r.totalCents)
        .put("count", r.count)
        .put("days", r.daysSpanned)
        .put("range", r.rangeLabel)

    // ── 反序列化（全程容错） ─────────────────────────────────────

    fun fromJson(json: String): Pair<List<ChatItem>, List<AssistantEngine.HistoryTurn>>? {
        return try {
            val root = JSONObject(json)
            val items = mutableListOf<ChatItem>()
            // 连 items 字段都没有 = 不是一段对话，视作没存过
            val arr = root.optJSONArray("items") ?: return null
            for (i in 0 until arr.length()) {
                // 单条坏了丢这一条，不影响其余
                runCatching { parseItem(arr.getJSONObject(i)) }.getOrNull()?.let { items += it }
            }
            val history = mutableListOf<AssistantEngine.HistoryTurn>()
            root.optJSONArray("history")?.let { hArr ->
                for (i in 0 until hArr.length()) {
                    runCatching {
                        val h = hArr.getJSONObject(i)
                        AssistantEngine.HistoryTurn(h.getString("q"), h.getString("c"))
                    }.getOrNull()?.let { history += it }
                }
            }
            Pair(items.takeLast(MAX_ITEMS), history.takeLast(5))
        } catch (e: Exception) {
            null
        }
    }

    private fun parseItem(o: JSONObject): ChatItem = when (o.getString("t")) {
        "user" -> ChatItem.User(o.getString("text"))

        "answer" -> ChatItem.Answer(
            AssistantEngine.AssistantAnswer.Answer(
                spec = parseSpec(o.getJSONObject("spec")),
                result = parseResult(o.getJSONObject("result")),
                explain = o.getString("explain"),
                conditionText = o.getString("cond")
            )
        )

        "monthly" -> ChatItem.Monthly(
            AssistantEngine.AssistantAnswer.Monthly(
                result = parseResult(o.getJSONObject("result")),
                lines = o.getJSONArray("lines").let { a -> (0 until a.length()).map { a.getString(it) } }
            )
        )

        "habits" -> ChatItem.Habits(
            AssistantEngine.AssistantAnswer.Habits(
                // 展示快照：排行卡只读 conditionText/top/defaultedTime，spec/result 不参与恢复
                spec = QuerySpec(preset = TimePreset.ALL),
                result = QueryResult.EMPTY,
                top = o.optJSONArray("top")?.let { a ->
                    (0 until a.length()).mapNotNull { i ->
                        runCatching {
                            val m = a.getJSONObject(i)
                            MerchantSum(m.getString("m"), m.getInt("n"), m.getLong("c"))
                        }.getOrNull()
                    }
                } ?: emptyList(),
                conditionText = o.getString("cond"),
                defaultedTime = o.optBoolean("defaulted", false)
            )
        )

        "reply" -> ChatItem.Reply(
            when (o.getString("kind")) {
                "refusal" -> AssistantEngine.AssistantAnswer.Refusal(
                    code = runCatching { QueryPrompt.RefusalCode.valueOf(o.getString("code")) }
                        .getOrDefault(QueryPrompt.RefusalCode.OUT_OF_SCOPE),
                    message = o.getString("msg"),
                    suggestions = o.optJSONArray("sugg")?.let { a ->
                        (0 until a.length()).map { a.getString(it) }
                    } ?: emptyList()
                )
                "fallback" -> AssistantEngine.AssistantAnswer.Fallback(
                    keyword = o.getString("kw"),
                    result = parseResult(o.getJSONObject("result"))
                )
                else -> AssistantEngine.AssistantAnswer.Offline(
                    message = o.getString("msg"),
                    result = if (o.isNull("result")) null else parseResult(o.getJSONObject("result"))
                )
            }
        )

        "proposal" -> ChatItem.Proposal(
            proposal = AssistantEngine.MemoryProposal(
                kind = o.getString("kind"),
                content = o.getString("content"),
                keywords = o.getString("kw"),
                source = o.getString("src")
            ),
            confirmed = o.optBoolean("ok", false)
        )

        else -> throw IllegalArgumentException("unknown type ${o.getString("t")}")
    }

    private fun parseSpec(o: JSONObject): QuerySpec = QuerySpec(
        preset = runCatching { TimePreset.valueOf(o.getString("preset")) }.getOrDefault(TimePreset.THIS_MONTH),
        customFrom = optDate(o, "from"),
        customTo = optDate(o, "to"),
        categoryIds = o.optJSONArray("cats")?.let { a -> (0 until a.length()).mapNotNull { it.toLongOrNull(a) } }?.toSet() ?: emptySet(),
        excludeCategoryIds = o.optJSONArray("exCats")?.let { a -> (0 until a.length()).mapNotNull { it.toLongOrNull(a) } }?.toSet() ?: emptySet(),
        unclassifiedOnly = o.optBoolean("unclassified"),
        pendingOnly = o.optBoolean("pending"),
        keyword = o.optString("kw"),
        amountMinCents = if (o.isNull("min")) null else o.getLong("min"),
        amountMaxCents = if (o.isNull("max")) null else o.getLong("max"),
        orderBy = runCatching { OrderBy.valueOf(o.getString("order")) }.getOrDefault(OrderBy.TIME_DESC)
    )

    private fun parseResult(o: JSONObject): QueryResult = QueryResult(
        records = emptyList(),
        totalCents = o.getLong("total"),
        count = o.getInt("count"),
        byCategory = emptyList(),
        rangeLabel = o.getString("range"),
        autoCount = 0,
        daysSpanned = o.optInt("days", 1)
    )

    private fun optDate(o: JSONObject, key: String) =
        if (o.isNull(key)) null else runCatching { java.time.LocalDate.parse(o.getString(key)) }.getOrNull()

    private fun Int.toLongOrNull(a: JSONArray): Long? = runCatching { a.getString(this).toLong() }.getOrNull()
}

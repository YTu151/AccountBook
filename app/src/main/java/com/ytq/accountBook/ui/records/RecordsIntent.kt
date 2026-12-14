package com.ytq.accountBook.ui.records

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import java.time.LocalDate
import java.time.YearMonth

/**
 * 「从统计页点某一个分类，钻进明细页看它」这个动作的参数。
 *
 * 为什么不用导航参数（`records?categoryId=...`）：
 * 明细页是 Tab 根页，用带参路由会让同一个 Tab 在栈里出现两份，
 * 底栏高亮、返回键、「再点一次底栏会怎样」全都要重新解释一遍。
 * 这里改成一条容量为 1 的通道：谁在听谁收到，收到就照做一次，
 * 页面从别的 Tab 切回来时不会把上一次的条件再套一遍。
 */
data class RecordsIntent(
    val month: YearMonth,
    /** 具体分类。null 表示不按分类筛（配合 [unclassifiedOnly] 或纯看月份） */
    val categoryId: Long? = null,
    val unclassifiedOnly: Boolean = false,
    /**
     * 周/年统计钻取带的自定义区间（周一～周日 / 1月1日～12月31日）。
     * null = 按 [month] 整月看（月统计的老行为，明细页保留月份导航）。
     * 一周可能跨两个月，YearMonth 表达不了，必须走自定义区间
     */
    val customFrom: LocalDate? = null,
    val customTo: LocalDate? = null
)

object RecordsIntentBus {

    /**
     * CONFLATED：只保留最后一次。连点三个分类时只会采用最后那个，
     * 不会排队把三次跳转都演一遍
     */
    private val channel = Channel<RecordsIntent>(Channel.CONFLATED)

    val intents = channel.receiveAsFlow()

    fun send(intent: RecordsIntent) {
        channel.trySend(intent)
    }
}

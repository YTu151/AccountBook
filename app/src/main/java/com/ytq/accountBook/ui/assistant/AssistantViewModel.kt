package com.ytq.accountBook.ui.assistant

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.assistant.AssistantEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 对话流里的一个条目。Engine 的回答类型直接透传 ——
 * UI 只负责画，不再做一层「翻译」，避免两处各养一套语义。
 */
sealed interface ChatItem {
    data class User(val text: String) : ChatItem
    data class Answer(val answer: AssistantEngine.AssistantAnswer.Answer) : ChatItem
    data class Reply(val answer: AssistantEngine.AssistantAnswer) : ChatItem
    data class Monthly(val answer: AssistantEngine.AssistantAnswer.Monthly) : ChatItem

    /** 消费习惯排行卡 */
    data class Habits(val answer: AssistantEngine.AssistantAnswer.Habits) : ChatItem

    /** 记忆提议卡。confirmed=true 后仍留在流里，让「记住过什么」有迹可循 */
    data class Proposal(
        val proposal: AssistantEngine.MemoryProposal,
        val confirmed: Boolean = false
    ) : ChatItem
}

data class AssistantUiState(
    val items: List<ChatItem> = emptyList(),
    val input: String = "",
    val busy: Boolean = false,
    val hasKey: Boolean = true
) {
    val canSend: Boolean get() = input.isNotBlank() && !busy
}

class AssistantViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository

    /** 引擎每问一次都重新读 config —— 用户在设置页改完 key 回来就生效，不用重启 */
    private val engine = AssistantEngine(repo) { repo.aiConfig() }

    /** 最近 5 轮上文。存展示文本（问题 + 条件回显），「上个月呢」靠它补全省略 */
    private val history = ArrayDeque<AssistantEngine.HistoryTurn>(5)

    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val hasKey = repo.aiConfig().isUsable
            // 进页就恢复上次对话。存的是展示快照，恢复失败就当没存过，页面照常
            val (savedItems, savedHistory) = ChatLogStore.load(repo)
            savedHistory.forEach { if (history.size >= 5) history.removeFirst(); history.addLast(it) }
            _state.update { it.copy(hasKey = hasKey, items = savedItems) }
        }
    }

    fun setInput(v: String) = _state.update { it.copy(input = v) }

    /** 每次对话流变化后落盘。超过上限从最老的丢 */
    private fun persist() {
        viewModelScope.launch {
            ChatLogStore.save(repo, _state.value.items.takeLast(ChatLogStore.MAX_ITEMS), history.toList())
        }
    }

    /** 清空对话。确认弹窗在 UI 层，这里只管删 */
    fun clearChat() {
        history.clear()
        _state.update { it.copy(items = emptyList()) }
        viewModelScope.launch { ChatLogStore.clear(repo) }
    }

    /** 底部常驻快捷条件。点一下比打字快，还能顺手学会这套查询语言 */
    fun quick(chip: String) {
        if (chip == "本月月报") {
            monthly()
        } else {
            send(chip)
        }
    }

    fun send(text: String) {
        val question = text.trim()
        if (question.isEmpty() || _state.value.busy) return

        _state.update { it.copy(input = "", busy = true, items = it.items + ChatItem.User(question)) }
        viewModelScope.launch {
            // 祈使词先检测：这是本地活，不花一次模型调用
            val proposal = engine.proposeMemory(question)
            if (proposal != null) {
                _state.update {
                    it.copy(busy = false, items = (it.items + ChatItem.Proposal(proposal)).takeLast(ChatLogStore.MAX_ITEMS))
                }
                persist()
                return@launch
            }

            val answer = engine.ask(question, history.toList())
            rememberTurn(question, answer)

            _state.update {
                it.copy(
                    busy = false,
                    items = (it.items + when (answer) {
                        is AssistantEngine.AssistantAnswer.Answer -> ChatItem.Answer(answer)
                        is AssistantEngine.AssistantAnswer.Monthly -> ChatItem.Monthly(answer)
                        is AssistantEngine.AssistantAnswer.Habits -> ChatItem.Habits(answer)
                        else -> ChatItem.Reply(answer)
                    }).takeLast(ChatLogStore.MAX_ITEMS)
                )
            }
            persist()
        }
    }

    private fun rememberTurn(question: String, answer: AssistantEngine.AssistantAnswer) {
        // 只把「有条件」的轮次存进上文。拒答/降级存「没查」会污染省略号补全——
        // 「那餐饮呢」跟在拒答后面时，补全依据应该是上一次问成功的那轮
        val condition = when (answer) {
            is AssistantEngine.AssistantAnswer.Answer -> answer.conditionText
            is AssistantEngine.AssistantAnswer.Habits -> answer.conditionText
            else -> return
        }
        if (history.size >= 5) history.removeFirst()
        history.addLast(AssistantEngine.HistoryTurn(question, condition))
    }

    private fun monthly() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, items = it.items + ChatItem.User("本月月报")) }
        viewModelScope.launch {
            val answer = engine.monthly()
            _state.update {
                it.copy(busy = false, items = (it.items + ChatItem.Monthly(answer)).takeLast(ChatLogStore.MAX_ITEMS))
            }
            persist()
        }
    }

    /** 点「记住」才落库。铁律：模型（和引擎）都不能绕过这一下 */
    fun confirmProposal(item: ChatItem.Proposal) {
        viewModelScope.launch {
            engine.confirmMemory(item.proposal)
            _state.update { s ->
                s.copy(items = s.items.map { if (it == item) item.copy(confirmed = true) else it })
            }
            persist()
        }
    }

    fun dismissProposal(item: ChatItem.Proposal) {
        _state.update { s -> s.copy(items = s.items - item) }
        persist()
    }
}

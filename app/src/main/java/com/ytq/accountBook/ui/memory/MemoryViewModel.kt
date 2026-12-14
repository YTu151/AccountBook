package com.ytq.accountBook.ui.memory

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.entity.AiMemory
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MemoryEditState(
    val id: Long,
    val content: String,
    val keywords: String
)

class MemoryViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository

    /** 列表实时刷：停用/删除/编辑后列表立刻变，不用手动 reload */
    val memories: StateFlow<List<AiMemory>> = repo.observeMemories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun toggle(memory: AiMemory) {
        viewModelScope.launch {
            if (memory.isEnabled) repo.disableMemory(memory.id)
            else repo.updateMemory(memory.copy(isEnabled = true))
        }
    }

    fun delete(memory: AiMemory) {
        viewModelScope.launch { repo.deleteMemory(memory.id) }
    }

    fun disableAll() {
        viewModelScope.launch { repo.disableAllMemories() }
    }

    fun saveEdit(id: Long, content: String, keywords: String) {
        viewModelScope.launch {
            val current = memories.value.firstOrNull { it.id == id } ?: return@launch
            repo.updateMemory(
                current.copy(
                    content = content.trim().take(120),
                    keywords = keywords.trim().replace('，', ' ').take(60)
                )
            )
        }
    }
}

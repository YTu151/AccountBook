package com.ytq.accountBook.ui.importer

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.ai.AiConfig
import com.ytq.accountBook.data.ai.ClassifyRequest
import com.ytq.accountBook.data.ai.DeepSeekClassifier
import com.ytq.accountBook.data.ai.MerchantSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AiSettingsState(
    val loading: Boolean = true,
    val apiKey: String = "",
    val baseUrl: String = AiConfig.DEFAULT_BASE_URL,
    val model: String = AiConfig.DEFAULT_MODEL,
    val lastCallAt: Long? = null,
    val testing: Boolean = false,
    val testResult: String? = null,
    val testOk: Boolean = false,
    val dirty: Boolean = false
) {
    val canSave: Boolean get() = dirty && !testing
    val hasKey: Boolean get() = apiKey.isNotBlank()
}

class AiSettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository

    private val _state = MutableStateFlow(AiSettingsState())
    val state: StateFlow<AiSettingsState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val config = repo.aiConfig()
            val last = repo.lastAiCallAt()
            _state.update {
                it.copy(
                    loading = false,
                    apiKey = config.apiKey,
                    baseUrl = config.baseUrl,
                    model = config.model,
                    lastCallAt = last
                )
            }
        }
    }

    fun setApiKey(v: String) = _state.update {
        it.copy(apiKey = v, dirty = true, testResult = null)
    }

    fun setBaseUrl(v: String) = _state.update {
        it.copy(baseUrl = v, dirty = true, testResult = null)
    }

    fun setModel(v: String) = _state.update {
        it.copy(model = v, dirty = true, testResult = null)
    }

    fun save(onSaved: (String) -> Unit) {
        val s = _state.value
        viewModelScope.launch {
            repo.saveAiConfig(s.apiKey, s.baseUrl, s.model)
            _state.update { it.copy(dirty = false) }
            onSaved(if (s.hasKey) "已保存" else "已保存（没有 key，导入时不会调用 AI）")
        }
    }

    /**
     * 测试连接。**必须真发一次请求** ——
     * 只校验「格式像不像 key」没有任何意义，key 过期、余额不足、
     * 模型名写错，都要到真正调用时才会暴露，那时候你正导着一份账单。
     */
    fun test() {
        val s = _state.value
        if (s.testing) return
        if (!s.hasKey) {
            _state.update { it.copy(testResult = "先填 key", testOk = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(testing = true, testResult = null) }
            val config = AiConfig(s.apiKey.trim(), s.baseUrl, s.model)
            val result = runCatching {
                DeepSeekClassifier(config).classify(
                    ClassifyRequest(
                        merchants = listOf(MerchantSample("星巴克")),
                        categories = listOf("餐饮", "交通", "购物")
                    )
                )
            }
            _state.update { st ->
                result.fold(
                    onSuccess = { guesses ->
                        val g = guesses.firstOrNull()
                        st.copy(
                            testing = false,
                            testOk = true,
                            testResult = if (g?.category != null) {
                                "通了：星巴克 → ${g.category}"
                            } else {
                                "通了，但模型没给出分类（这不算错，正式导入时也会这样）"
                            }
                        )
                    },
                    onFailure = { e ->
                        st.copy(
                            testing = false,
                            testOk = false,
                            testResult = e.message ?: "调用失败"
                        )
                    }
                )
            }
            if (_state.value.testOk) repo.markAiCalled()
        }
    }
}

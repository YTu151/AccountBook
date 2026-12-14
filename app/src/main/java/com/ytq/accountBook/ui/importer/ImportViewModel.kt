package com.ytq.accountBook.ui.importer

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.importer.BillCsvParser
import com.ytq.accountBook.data.importer.BillXlsxParser
import com.ytq.accountBook.data.importer.CsvParseResult
import com.ytq.accountBook.data.importer.ImportOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ImportUiState {
    data object Idle : ImportUiState
    data class Busy(val step: String) : ImportUiState
    data class Done(val outcome: ImportOutcome, val undone: Boolean = false) : ImportUiState
    data class Failed(val message: String, val hint: String? = null) : ImportUiState
}

class ImportViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as AccountBookApplication).repository

    private val _state = MutableStateFlow<ImportUiState>(ImportUiState.Idle)
    val state: StateFlow<ImportUiState> = _state.asStateFlow()

    fun start(uri: Uri) {
        if (_state.value is ImportUiState.Busy) return
        viewModelScope.launch {
            _state.value = ImportUiState.Busy("正在读取文件…")
            try {
                val bytes = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.use { it.readBytes() }
                } ?: throw IllegalStateException("文件打不开")

                if (bytes.size > MAX_BYTES) {
                    _state.value = ImportUiState.Failed(
                        "文件有 ${bytes.size / 1024 / 1024} MB，太大了",
                        "微信/支付宝导出的单月账单通常只有几百 KB。选错文件了？"
                    )
                    return@launch
                }

                _state.value = ImportUiState.Busy("正在解析…")
                val parsed = withContext(Dispatchers.Default) { parseBill(bytes) }

                if (parsed.bills.isEmpty()) {
                    _state.value = emptyResult(parsed)
                    return@launch
                }

                val outcome = repo.importBills(parsed) { step ->
                    _state.update { s ->
                        if (s is ImportUiState.Busy) s.copy(step = step) else s
                    }
                }
                _state.value = ImportUiState.Done(outcome)
            } catch (e: Exception) {
                _state.value = ImportUiState.Failed(
                    e.message ?: "导入失败",
                    "如果反复失败，可以在电脑上打开 CSV 看一眼，确认第一行附近有「交易时间」。"
                )
            }
        }
    }

    /** 撤销只对当前结果页有效。离开页面后再回来，[ImportUiState] 已经回到 Idle 了 */
    fun undo() {
        val current = _state.value as? ImportUiState.Done ?: return
        if (current.undone) return
        viewModelScope.launch {
            repo.undoImport(current.outcome)
            _state.value = current.copy(undone = true)
        }
    }

    fun reset() {
        _state.value = ImportUiState.Idle
    }

    /**
     * 按文件**内容**分派解析器，不按扩展名 —— 微信导出的文件名带括号和中文，
     * 而且用户可能随手改过名，扩展名靠不住。
     *
     * - `PK` 开头且解出 xl/workbook.xml → 微信新版 xlsx
     * - `PK` 开头但没有 workbook → zip 压缩包（微信邮件 zip、支付宝记账本加密 zip），
     *   直接报错让人去解压，不把 zip 当文本解析出一堆乱码行
     * - 其余一律当 CSV（微信旧版 UTF-8、支付宝网页版 GBK、记账本 GBK 都能吃）
     */
    private fun parseBill(bytes: ByteArray): CsvParseResult = when {
        BillXlsxParser.isXlsx(bytes) -> BillXlsxParser.parse(bytes)
        isZip(bytes) -> throw IllegalStateException(ZIP_HINT)
        else -> BillCsvParser.parse(bytes)
    }

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()

    /**
     * 空结果的提示要能指出**是哪一步空掉的**。
     * 只说「没有可导入的数据」，你会以为是文件坏了；
     * 说「这份账单里只有收入，没有支出」，你立刻知道选错时间段了。
     */
    private fun emptyResult(p: CsvParseResult): ImportUiState.Failed {
        val reasons = buildList {
            if (p.skippedIncome > 0) add("收入 ${p.skippedIncome} 笔")
            if (p.skippedNeutral > 0) add("转账等中性交易 ${p.skippedNeutral} 笔")
            if (p.failedRows > 0) add("格式坏掉 ${p.failedRows} 行")
        }
        return when {
            p.totalDataRows == 0 -> ImportUiState.Failed(
                "这个文件里没有账单行",
                "确认选的是微信「用于个人对账」导出的账单（xlsx/CSV 都行）或支付宝导出的 CSV，不是截图。"
            )
            reasons.isNotEmpty() -> ImportUiState.Failed(
                "没有可导入的支出",
                "共 ${p.totalDataRows} 行：${reasons.joinToString("，")}。"
            )
            else -> ImportUiState.Failed(
                "没有可导入的支出",
                "共 ${p.totalDataRows} 行，但没有一行是支出。是不是导出成了收款账单？"
            )
        }
    }

    companion object {
        /** 单月账单几百 KB，20MB 已经明显是选错了文件 */
        private const val MAX_BYTES = 20 * 1024 * 1024

        /** zip 不是 xlsx 时的提示。支付宝记账本导出的 zip 还带密码，解压要输 */
        private const val ZIP_HINT =
            "这是一个 zip 压缩包，不能直接导入。" +
                "微信发到邮箱的 zip、支付宝记账本导出的 zip（要输解压密码）都请先解压，" +
                "再导入里面的账单文件。"
    }
}

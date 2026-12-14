package com.ytq.accountBook.ui.importer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ytq.accountBook.data.importer.ImportOutcome
import com.ytq.accountBook.data.importer.ModelDecision
import com.ytq.accountBook.data.query.QueryEngine
import com.ytq.accountBook.ui.components.AppCard
import com.ytq.accountBook.ui.components.CardDivider
import com.ytq.accountBook.ui.components.CardHeader
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.BrandBlueLight
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.theme.PageBg
import com.ytq.accountBook.ui.util.Dates

/**
 * 导入账单（P4）。
 *
 * 这一页的核心不是「选个文件」，是**导入完那三行数字**：
 * 128 笔进去，5 笔待确认，中间 123 笔干了什么必须看得见。
 * 看不见的自动化等于黑盒 —— 出问题你不知道该怀疑哪一步，
 * 下次就不敢用了。
 */
@Composable
fun ImportScreen(
    onBack: () -> Unit,
    onOpenPending: () -> Unit,
    onOpenAiSettings: () -> Unit,
    viewModel: ImportViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::start) }

    Scaffold(containerColor = PageBg) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "‹ 返回",
                    fontSize = 14.sp,
                    color = InkMedium,
                    modifier = Modifier
                        .clickable(onClick = onBack)
                        .padding(vertical = 6.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "导入账单",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkStrong
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(52.dp))
            }

            when (val s = state) {
                is ImportUiState.Idle -> IdleContent(
                    onPick = { picker.launch(arrayOf("*/*")) },
                    onOpenAiSettings = onOpenAiSettings
                )
                is ImportUiState.Busy -> BusyContent(s.step)
                is ImportUiState.Failed -> FailedContent(
                    message = s.message,
                    hint = s.hint,
                    onRetry = {
                        viewModel.reset()
                        picker.launch(arrayOf("*/*"))
                    }
                )
                is ImportUiState.Done -> DoneContent(
                    outcome = s.outcome,
                    undone = s.undone,
                    onUndo = viewModel::undo,
                    onOpenPending = onOpenPending,
                    onFinish = {
                        viewModel.reset()
                        onBack()
                    }
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun IdleContent(onPick: () -> Unit, onOpenAiSettings: () -> Unit) {
    AppCard {
        CardHeader(title = "怎么拿到账单")
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            StepLine("微信", "我 → 服务 → 钱包 → 账单 → 常见问题 → 下载账单 → 用于个人对账")
            Spacer(Modifier.height(8.dp))
            StepLine("支付宝", "网页版 alipay.com → 账单 → 导出；或 App 内「记账本」→ 导出明细")
            Spacer(Modifier.height(10.dp))
            Text(
                text = "微信导出的 xlsx 或 CSV、支付宝网页版 CSV、支付宝记账本导出解压后的 CSV，" +
                    "都能直接导；zip 压缩包要先解压。",
                fontSize = 11.sp,
                color = InkWeak
            )
        }
        Spacer(Modifier.height(6.dp))
    }

    AppCard {
        CardHeader(title = "三个坑，已经替你填了")
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Bullet("编码不同", "微信 UTF-8 带 BOM，支付宝 GBK。自动探测，不用你管")
            Spacer(Modifier.height(6.dp))
            Bullet("表头不在第一行", "微信前面有十几行说明，会自动跳过")
            Spacer(Modifier.height(6.dp))
            Bullet("同月导两次", "按交易单号去重，第二次一笔都不会重复")
        }
        Spacer(Modifier.height(6.dp))
    }

    PrimaryButton(text = "选择账单文件", onClick = onPick)

    AppCard {
        CardHeader(title = "隐私")
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = "文件只在这台手机上解析，整份账单不会上传。" +
                    "发给 AI 的只有去重后的商户名，最多 60 个一批 —— " +
                    "不带金额、不带时间、不带备注原文。",
                fontSize = 11.sp,
                color = InkMedium
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "不想用 AI 也行：不填 key 就全按本地规则走，认不出的落待确认，钱照样记上。",
                fontSize = 11.sp,
                color = InkWeak
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "AI 设置 ›",
                fontSize = 12.sp,
                color = BrandBlue,
                modifier = Modifier
                    .clickable(onClick = onOpenAiSettings)
                    .padding(vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun BusyContent(step: String) {
    AppCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = BrandBlue,
                strokeWidth = 2.dp
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(text = step, fontSize = 14.sp, color = InkStrong)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "别切走，导入完成前关掉会中断",
                    fontSize = 11.sp,
                    color = InkWeak
                )
            }
        }
    }
}

@Composable
private fun FailedContent(message: String, hint: String?, onRetry: () -> Unit) {
    AppCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = message, fontSize = 15.sp, color = ExpenseRed)
            hint?.let {
                Spacer(Modifier.height(8.dp))
                Text(text = it, fontSize = 12.sp, color = InkMedium)
            }
        }
        Spacer(Modifier.height(6.dp))
    }
    PrimaryButton(text = "换一个文件", onClick = onRetry)
}

@Composable
private fun DoneContent(
    outcome: ImportOutcome,
    undone: Boolean,
    onUndo: () -> Unit,
    onOpenPending: () -> Unit,
    onFinish: () -> Unit
) {
    var showModelList by remember { mutableStateOf(false) }

    AppCard {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = if (undone) {
                    "已撤销，这批记录都删掉了"
                } else {
                    "${outcome.sourceLabel}账单导入完成"
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = InkStrong
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append("${outcome.encoding} · 共 ${outcome.totalRows} 行数据")
                    if (outcome.failedRows > 0) append(" · ${outcome.failedRows} 行格式有问题")
                },
                fontSize = 11.sp,
                color = InkWeak
            )
        }
        Spacer(Modifier.height(6.dp))
    }

    AppCard {
        StatRow("新增", "${outcome.insertedCount} 笔", InkStrong)
        StatRow(
            "跳过重复",
            buildString {
                append("${outcome.duplicateCount} 笔")
                if (outcome.duplicateInRecycle > 0) append("（其中 ${outcome.duplicateInRecycle} 笔在回收站）")
            },
            InkMedium
        )
        if (outcome.skippedIncome > 0 || outcome.skippedNeutral > 0) {
            StatRow(
                "没算进来的",
                buildString {
                    if (outcome.skippedIncome > 0) append("收入 ${outcome.skippedIncome}")
                    if (outcome.skippedIncome > 0 && outcome.skippedNeutral > 0) append(" · ")
                    if (outcome.skippedNeutral > 0) append("转账等 ${outcome.skippedNeutral}")
                },
                InkWeak
            )
        }
        Spacer(Modifier.height(2.dp))
        CardDivider()
        Spacer(Modifier.height(2.dp))

        StatRow("按规则归类", "${outcome.byRule} 笔", InkStrong)
        if (outcome.byExport > 0) {
            StatRow("自带分类", "${outcome.byExport} 笔", InkStrong)
        }
        StatRowClickable(
            label = "按模型判断",
            value = "${outcome.byModel} 笔" + if (outcome.byModel > 0) "  ›" else "",
            enabled = outcome.byModel > 0,
            onClick = { showModelList = !showModelList }
        )
        StatRowClickable(
            label = "待你确认",
            value = "${outcome.pendingCount} 笔  ›",
            enabled = outcome.pendingCount > 0,
            onClick = onOpenPending,
            accent = outcome.pendingCount > 0
        )

        outcome.aiError?.let { err ->
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(
                    text = "AI 没调成：$err",
                    fontSize = 11.sp,
                    color = ExpenseRed
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "这些记录已经在库里了，只是分类空着。补好 key 后可以手动确认，" +
                        "下次导入也会学会。",
                    fontSize = 11.sp,
                    color = InkWeak
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }

    if (showModelList && outcome.modelDecisions.isNotEmpty()) {
        ModelDecisionCard(outcome.modelDecisions)
    }

    if (!undone && outcome.insertedCount > 0) {
        DangerTextButton(
            text = "撤销这次导入",
            hint = "只在这个页面有效。离开后就撤不了了 —— 那时要删去回收站逐条恢复"
        ) { onUndo() }
    }

    PrimaryButton(
        text = if (undone) "完成" else "完成（${outcome.insertedCount} 笔已记账）",
        onClick = onFinish
    )
}

@Composable
private fun ModelDecisionCard(rows: List<ModelDecision>) {
    AppCard {
        CardHeader(
            title = "AI 这样判的",
            trailing = "${rows.size} 笔"
        )
        Text(
            text = "扫一眼有没有明显错的。点进去能改，改一次 AI 就记住了。",
            fontSize = 11.sp,
            color = InkWeak,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
        )
        // 只显示前 40 条。再长就没人看了，真想逐条核对应该去明细页筛
        rows.take(40).forEachIndexed { index, row ->
            if (index > 0) CardDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.merchant.ifBlank { "（无商户名）" },
                        fontSize = 13.sp,
                        color = InkStrong
                    )
                    Text(
                        text = Dates.monthDay(Dates.toLocalDate(row.occurredAt)),
                        fontSize = 11.sp,
                        color = InkWeak
                    )
                }
                Text(
                    text = row.categoryName,
                    fontSize = 12.sp,
                    color = BrandBlue,
                    modifier = Modifier
                        .background(BrandBlueLight, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = QueryEngine.signedYuanText(row.amountCents),
                    fontSize = 13.sp,
                    color = InkMedium
                )
            }
        }
        if (rows.size > 40) {
            Text(
                text = "还有 ${rows.size - 40} 笔没列出来",
                fontSize = 11.sp,
                color = InkWeak,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}

// ── 小组件 ──────────────────────────────────────────────────────

@Composable
private fun StepLine(label: String, text: String) {
    Row {
        Text(
            text = label,
            fontSize = 12.sp,
            color = BrandBlue,
            modifier = Modifier.width(52.dp)
        )
        Text(text = text, fontSize = 12.sp, color = InkMedium)
    }
}

@Composable
private fun Bullet(title: String, text: String) {
    Row {
        Text(text = "·", fontSize = 12.sp, color = InkWeak, modifier = Modifier.width(10.dp))
        Column {
            Text(text = title, fontSize = 12.sp, color = InkStrong)
            Text(text = text, fontSize = 11.sp, color = InkWeak)
        }
    }
}

@Composable
private fun StatRow(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 13.sp, color = InkMedium)
        Spacer(Modifier.weight(1f))
        Text(text = value, fontSize = 13.sp, color = color)
    }
}

@Composable
private fun StatRowClickable(
    label: String,
    value: String,
    enabled: Boolean,
    onClick: () -> Unit,
    accent: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = if (enabled) InkStrong else InkWeak
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            fontSize = 13.sp,
            color = when {
                !enabled -> InkWeak
                accent -> BrandBlue
                else -> InkStrong
            }
        )
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        color = BrandBlue,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BrandBlue, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
}

@Composable
private fun DangerTextButton(text: String, hint: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = text, fontSize = 13.sp, color = ExpenseRed)
        Spacer(Modifier.height(3.dp))
        Text(text = hint, fontSize = 10.sp, color = InkWeak)
    }
}

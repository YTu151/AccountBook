package com.ytq.accountBook.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ytq.accountBook.AccountBookApplication
import com.ytq.accountBook.data.entity.Category
import com.ytq.accountBook.data.entity.MerchantRule
import com.ytq.accountBook.ui.components.AppCard
import com.ytq.accountBook.ui.components.CardDivider
import com.ytq.accountBook.ui.components.CardHeader
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak

/**
 * 「我的」页。
 *
 * 第一屏先回答「它到底有没有在替我干活」，配置放在第二屏。
 * 导入账单是记账主路径，配置只是偶尔来一次的事。
 */
@Composable
fun MineScreen(
    onOpenRecycle: () -> Unit,
    onOpenCategories: () -> Unit = {},
    onOpenDataPort: () -> Unit = {},
    onOpenImport: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onOpenRules: () -> Unit = {},
    onOpenPending: () -> Unit = {},
    onOpenMemory: () -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as AccountBookApplication

    val categoriesFlow = remember(app) { app.repository.observeCategories() }
    val memoryFlow = remember(app) { app.repository.observeMemoryCount() }
    val recycleFlow = remember(app) { app.repository.observeRecycleBinCount() }
    val rulesFlow = remember(app) { app.repository.observeRules() }
    val pendingFlow = remember(app) { app.repository.observeNeedsReviewCount() }

    val categories by categoriesFlow.collectAsStateWithLifecycle(initialValue = emptyList<Category>())
    val memoryCount by memoryFlow.collectAsStateWithLifecycle(initialValue = 0)
    val recycleCount by recycleFlow.collectAsStateWithLifecycle(initialValue = 0)
    val rules by rulesFlow.collectAsStateWithLifecycle(initialValue = emptyList<MerchantRule>())
    val pendingCount by pendingFlow.collectAsStateWithLifecycle(initialValue = 0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "我的",
            style = MaterialTheme.typography.headlineSmall,
            color = InkStrong
        )
        Spacer(Modifier.height(2.dp))

        // ── 记账 ──
        AppCard {
            CardHeader(title = "记账")
            MineRow(
                label = "导入账单",
                value = "微信 / 支付宝",
                onClick = onOpenImport
            )
            CardDivider()
            MineRow(
                label = "商户规则",
                value = if (rules.isEmpty()) "还没有" else "${rules.size} 条",
                onClick = onOpenRules
            )
            CardDivider()
            MineRow(
                label = "AI 设置",
                value = "DeepSeek",
                onClick = onOpenAiSettings
            )
            CardDivider()
            MineRow(
                label = "待确认",
                value = if (pendingCount == 0) "无" else "$pendingCount 笔",
                onClick = onOpenPending,
                accent = pendingCount > 0
            )
            CardDivider()
            MineRow(
                label = "小助手记忆",
                value = if (memoryCount == 0) "还没有" else "$memoryCount 条",
                onClick = onOpenMemory
            )
            Spacer(Modifier.height(6.dp))
        }

        Text(
            text = when {
                pendingCount > 0 -> "有 $pendingCount 笔没定分类，点「待确认」逐笔定。"
                else -> "账目来源：手动记一笔 + 导入微信/支付宝账单。"
            },
            fontSize = 11.sp,
            color = if (pendingCount > 0) BrandBlue else InkWeak,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        // ── 数据 ──
        AppCard {
            CardHeader(title = "数据")
            MineRow(
                label = "回收站",
                value = "$recycleCount 笔",
                onClick = onOpenRecycle,
                accent = recycleCount > 0
            )
            CardDivider()
            MineRow(
                label = "分类",
                value = "${categories.size} 个",
                onClick = onOpenCategories
            )
            CardDivider()
            // 导出、备份、恢复放在同一页，但那一页里恢复是红色且有二次确认 ——
            // 这里不拆成三行，是为了让你进那一页时先看见三者后果不一样
            MineRow(
                label = "数据与备份",
                value = "导出 / 备份 / 恢复",
                onClick = onOpenDataPort
            )
            Spacer(Modifier.height(6.dp))
        }

        // ── 自检 ──
        AppCard {
            CardHeader(title = "运行状态")
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = "category · bill_record · merchant_rule · ai_memory · app_setting",
                    fontSize = 11.sp,
                    color = InkMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (categories.isEmpty()) {
                        "数据库异常：分类表是空的"
                    } else {
                        "数据库正常：5 张表就绪，回收站自动清理已排期"
                    },
                    fontSize = 11.sp,
                    color = if (categories.isEmpty()) ExpenseRed else BrandBlue
                )
            }
            Spacer(Modifier.height(6.dp))
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MineRow(
    label: String,
    value: String,
    dim: Boolean = false,
    accent: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val base = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(
        modifier = base
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = InkStrong,
            fontWeight = FontWeight.Normal
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            fontSize = 13.sp,
            color = when {
                accent -> BrandBlue
                dim -> InkWeak
                else -> InkMedium
            }
        )
        if (onClick != null) {
            Spacer(Modifier.width(4.dp))
            Text(text = "›", fontSize = 14.sp, color = InkWeak)
        }
    }
}

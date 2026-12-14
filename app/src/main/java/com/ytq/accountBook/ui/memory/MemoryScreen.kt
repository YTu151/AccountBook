package com.ytq.accountBook.ui.memory

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ytq.accountBook.data.entity.AiMemory
import com.ytq.accountBook.ui.components.AppCard
import com.ytq.accountBook.ui.components.CardDivider
import com.ytq.accountBook.ui.components.CardHeader
import com.ytq.accountBook.ui.components.EmptyHint
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.BrandBlueLight
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.theme.PageBg
import java.util.concurrent.TimeUnit

/**
 * 查账小助手的记忆页（技术方案 6.9）。
 *
 * 和商户规则页完全同一个道理：一个你不知道它记了什么的助手，
 * 错一次你就再也不敢信它。所以每条都可见、可改、可停用、可删。
 *
 * 90 天没用过的置灰并提示「可能已过时」——不自动删，
 * 你不一定天天问同类问题，删了就没有了。
 */
@Composable
fun MemoryScreen(onBack: () -> Unit) {
    val vm: MemoryViewModel = viewModel()
    val memories by vm.memories.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<MemoryEditState?>(null) }
    var confirmDisableAll by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "查账小助手记住的事（${memories.count { it.isEnabled }}）",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = InkStrong
        )
        Text(
            text = "这些口径优先于模型的常识。点一条可以改文字和关键词。",
            fontSize = 11.sp,
            color = InkWeak
        )

        if (memories.isEmpty()) {
            AppCard {
                EmptyHint(
                    text = "还没有任何记忆",
                    hint = "在小助手里说「记住：吃饭算餐饮」，它会先问你确认"
                )
            }
        } else {
            if (memories.size > 50) {
                Text(
                    text = "记忆超过 50 条了，建议清理。太多会稀释注入质量。",
                    fontSize = 12.sp,
                    color = ExpenseRed
                )
            }
            AppCard {
                CardHeader(
                    title = "全部",
                    trailing = "全部停用",
                    trailingColor = InkMedium,
                    modifier = Modifier.clickable { confirmDisableAll = true }
                )
                CardDivider()
                LazyColumn {
                    items(memories, key = { it.id }) { memory ->
                        MemoryRow(memory, onEdit = { editing = MemoryEditState(memory.id, memory.content, memory.keywords) },
                            onToggle = { vm.toggle(memory) }, onDelete = { vm.delete(memory) })
                        if (memory != memories.last()) CardDivider()
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    // 编辑弹层
    editing?.let { e ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("改这条记忆", fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = e.content,
                        onValueChange = { editing = e.copy(content = it) },
                        label = { Text("内容") },
                        singleLine = false,
                        maxLines = 3
                    )
                    TextField(
                        value = e.keywords,
                        onValueChange = { editing = e.copy(keywords = it) },
                        label = { Text("关键词（空格分隔，用于命中注入）") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.saveEdit(e.id, e.content, e.keywords)
                    editing = null
                }) { Text("保存", color = BrandBlue) }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text("取消", color = InkMedium) }
            }
        )
    }

    // 全部停用需要确认：一次误触就丢掉所有口径，太贵了
    if (confirmDisableAll) {
        AlertDialog(
            onDismissRequest = { confirmDisableAll = false },
            title = { Text("全部停用？") },
            text = { Text("停用后小助手将不再参考你的口径。记录保留，随时可以逐条重新启用。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.disableAll()
                    confirmDisableAll = false
                }) { Text("停用", color = ExpenseRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisableAll = false }) { Text("取消", color = InkMedium) }
            }
        )
    }
}

@Composable
private fun MemoryRow(
    memory: AiMemory,
    onEdit: () -> Unit,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val stale = memory.isEnabled &&
        memory.lastUsedAt > 0 &&
        System.currentTimeMillis() - memory.lastUsedAt > TimeUnit.DAYS.toMillis(90)
    val kindLabel = when (memory.kind) {
        "ALIAS" -> "说法"
        "CORRECTION" -> "纠正"
        "PREFERENCE" -> "口径"
        else -> "事实"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = memory.content,
                fontSize = 13.sp,
                color = if (memory.isEnabled) InkStrong else InkWeak
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = buildString {
                    append(kindLabel)
                    append(" · 用过 ${memory.hitCount} 次")
                    if (!memory.isEnabled) append(" · 已停用")
                    if (stale) append(" · 90 天没用，可能已过时")
                },
                fontSize = 11.sp,
                color = InkWeak
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (memory.isEnabled) "停用" else "启用",
            fontSize = 12.sp,
            color = BrandBlue,
            modifier = Modifier
                .background(if (memory.isEnabled) BrandBlueLight else Color.Transparent, RoundedCornerShape(8.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "删",
            fontSize = 12.sp,
            color = ExpenseRed,
            modifier = Modifier
                .clickable(onClick = onDelete)
                .padding(horizontal = 6.dp, vertical = 5.dp)
        )
    }
}

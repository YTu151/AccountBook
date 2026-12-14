package com.ytq.accountBook.ui.category

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ytq.accountBook.ui.components.AppCard
import com.ytq.accountBook.ui.components.CardDivider
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.CardBg
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.theme.PageBg

/**
 * 分类管理（P3）。
 *
 * 三个动作的边界，页面上必须能看出来：
 * - **改名 / 换图标 / 调顺序**：只影响以后怎么选，历史流水跟着变成新名字（同一个 id）
 * - **停用**：从记账宫格消失，历史仍在、统计仍在。这是「用过的分类」唯一的下场
 * - **删除**：只对一笔都没用过的分类开放
 *
 * 所以整页没有「删除」的常驻按钮 —— 它只出现在「0 笔流水」的那些行里，
 * 没有流水的分类才看得到，别的地方根本不该给这个念头。
 */
@Composable
fun CategoryManageScreen(
    onBack: () -> Unit,
    viewModel: CategoryManageViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CategoryRow?>(null) }

    LaunchedEffect(state.toast) {
        state.toast?.let {
            snackbar.showSnackbar(it)
            viewModel.clearToast()
        }
    }

    Scaffold(
        containerColor = PageBg,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                    text = "分类",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkStrong
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "＋ 新增",
                    fontSize = 14.sp,
                    color = BrandBlue,
                    modifier = Modifier
                        .clickable { adding = true }
                        .padding(vertical = 6.dp)
                )
            }

            Text(
                text = "顺序就是记账页宫格的顺序。停用的分类不再出现在宫格里，" +
                    "但历史记录和统计都保持不变。",
                fontSize = 11.sp,
                color = InkMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "h-active") {
                    SectionHeader(
                        title = "启用中",
                        count = state.active.size,
                        hint = "长按不需要，点一行就能改"
                    )
                }
                item(key = "active-card") {
                    AppCard {
                        state.active.forEachIndexed { index, row ->
                            if (index > 0) CardDivider()
                            CategoryRowItem(
                                row = row,
                                canMoveUp = index > 0,
                                canMoveDown = index < state.active.lastIndex,
                                onMoveUp = { viewModel.move(row.category.id, -1) },
                                onMoveDown = { viewModel.move(row.category.id, 1) },
                                onClick = { editing = row }
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }

                if (state.archived.isNotEmpty()) {
                    item(key = "h-archived") {
                        SectionHeader(
                            title = "已停用",
                            count = state.archived.size,
                            hint = "历史流水仍显示这些分类"
                        )
                    }
                    item(key = "archived-card") {
                        AppCard {
                            state.archived.forEachIndexed { index, row ->
                                if (index > 0) CardDivider()
                                CategoryRowItem(
                                    row = row,
                                    canMoveUp = false,
                                    canMoveDown = false,
                                    onMoveUp = {},
                                    onMoveDown = {},
                                    onClick = { editing = row }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        CategoryEditDialog(
            title = "新增分类",
            initialName = "",
            initialEmoji = "❓",
            canDelete = false,
            isArchived = false,
            onDismiss = { adding = false },
            onSave = { name, emoji ->
                viewModel.add(name, emoji) { ok -> if (ok) adding = false }
            }
        )
    }

    editing?.let { row ->
        CategoryEditDialog(
            title = "编辑分类",
            initialName = row.category.name,
            initialEmoji = row.category.emoji,
            canDelete = row.canDelete,
            isArchived = row.category.isArchived,
            recordCount = row.recordCount,
            onDismiss = { editing = null },
            onSave = { name, emoji ->
                viewModel.update(row.category.id, name, emoji)
                editing = null
            },
            onToggleEnabled = {
                viewModel.setEnabled(row.category.id, row.category.isArchived)
                editing = null
            },
            onDelete = {
                viewModel.delete(row)
                editing = null
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, hint: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Text(text = title, fontSize = 13.sp, color = InkMedium)
        Spacer(Modifier.width(6.dp))
        Text(text = "$count", fontSize = 12.sp, color = InkWeak)
        Spacer(Modifier.weight(1f))
        Text(text = hint, fontSize = 10.sp, color = InkWeak)
    }
}

@Composable
private fun CategoryRowItem(
    row: CategoryRow,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onClick: () -> Unit
) {
    val c = row.category
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .background(PageBg, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = c.emoji, fontSize = 15.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = c.name,
                fontSize = 15.sp,
                color = if (c.isArchived) InkWeak else InkStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (c.isArchived || row.recordCount > 0) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (c.isArchived) "已停用 · ${row.recordCount} 笔历史"
                    else "${row.recordCount} 笔",
                    fontSize = 10.sp,
                    color = InkWeak
                )
            }
        }

        // 上下移动。不做拖拽排序：拖拽在手势和滚动之间打架，
        // 而分类最多二十几个，点两下比拖半天快
        if (!c.isArchived) {
            MoveButton(label = "↑", enabled = canMoveUp, onClick = onMoveUp)
            MoveButton(label = "↓", enabled = canMoveDown, onClick = onMoveDown)
        }
    }
}

@Composable
private fun MoveButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        fontSize = 15.sp,
        color = if (enabled) InkMedium else Color(0xFFDDE1E7),
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

/** 编辑 / 新增共用一个对话框。新增时底部没有「停用」「删除」两个按钮 */
@Composable
private fun CategoryEditDialog(
    title: String,
    initialName: String,
    initialEmoji: String,
    canDelete: Boolean,
    isArchived: Boolean,
    recordCount: Int = 0,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onToggleEnabled: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    var name by remember { mutableStateOf(initialName) }
    var emoji by remember { mutableStateOf(initialEmoji) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 16.sp, color = InkStrong) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(8) },
                    singleLine = true,
                    label = { Text("名称", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandBlue,
                        unfocusedBorderColor = Color(0xFFE3E6EB),
                        focusedContainerColor = CardBg,
                        unfocusedContainerColor = CardBg
                    )
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = emoji,
                    onValueChange = { emoji = it.take(4) },
                    singleLine = true,
                    label = { Text("图标", fontSize = 12.sp) },
                    modifier = Modifier.width(96.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandBlue,
                        unfocusedBorderColor = Color(0xFFE3E6EB),
                        focusedContainerColor = CardBg,
                        unfocusedContainerColor = CardBg
                    )
                )
                Spacer(Modifier.height(10.dp))
                // 不引 emoji 选择器（几千个 emoji 的库要好几 MB）。
                // 常用的这几个摆出来，够用；想用别的直接在输入框里粘
                val quick = listOf("🍜", "🚌", "🛍️", "🎬", "💊", "🏠", "📚", "✈️", "🐱", "💡", "🎁", "🔁")
                Text(text = "常用图标", fontSize = 10.sp, color = InkWeak)
                Spacer(Modifier.height(4.dp))
                quick.chunked(6).forEach { line ->
                    Row(modifier = Modifier.padding(vertical = 2.dp)) {
                        line.forEach { e ->
                            Box(
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(30.dp)
                                    .background(
                                        if (e == emoji) PageBg else Color.Transparent,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .border(
                                        0.5.dp,
                                        if (e == emoji) BrandBlue else Color(0xFFE3E6EB),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable { emoji = e },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = e, fontSize = 15.sp)
                            }
                        }
                    }
                }

                if (isArchived) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "这个分类已停用，历史记录里有 $recordCount 笔仍在用它。",
                        fontSize = 11.sp,
                        color = InkMedium
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, emoji) }) {
                Text("保存", color = BrandBlue)
            }
        },
        dismissButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (onToggleEnabled != null) {
                    TextButton(onClick = onToggleEnabled) {
                        Text(
                            text = if (isArchived) "重新启用" else "停用这个分类",
                            color = InkMedium
                        )
                    }
                }
                // 有流水时连按钮都不给：只给「停用」。
                // 摆一个灰着的「删除」在这儿，只会让人反复去点它
                if (onDelete != null && canDelete) {
                    TextButton(onClick = onDelete) {
                        Text("删除", color = ExpenseRed)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消", color = InkMedium) }
            }
        }
    )
}

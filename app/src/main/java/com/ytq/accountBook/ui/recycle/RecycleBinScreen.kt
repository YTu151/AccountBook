package com.ytq.accountBook.ui.recycle

import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ytq.accountBook.data.entity.BillRecord
import com.ytq.accountBook.data.entity.Category
import com.ytq.accountBook.data.query.QueryEngine
import com.ytq.accountBook.ui.components.AppCard
import com.ytq.accountBook.ui.components.CardDivider
import com.ytq.accountBook.ui.components.EmptyHint
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.theme.PageBg
import com.ytq.accountBook.ui.util.Dates
import com.ytq.accountBook.work.RecycleBinCleanupWorker

/**
 * 回收站。删除永远是软删除，所以这一页必须如实说明「还能恢复多久」。
 *
 * 设计上有一件事和明细页不同：这里每行都有「恢复 / 彻底删除」两个按钮，
 * 而明细页要点进去才能改。因为在这里你只有一个目的 —— 决定这条给不给它活路，
 * 多一步跳转就是多一次犹豫。
 */
@Composable
fun RecycleBinScreen(
    onBack: () -> Unit,
    viewModel: RecycleBinViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var purgeTarget by remember { mutableStateOf<BillRecord?>(null) }
    var showPurgeAll by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
    ) {
        // 顶栏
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
                text = "回收站",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = InkStrong
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = if (state.count > 0) "清空" else "",
                fontSize = 14.sp,
                color = if (state.count > 0) ExpenseRed else Color.Transparent,
                modifier = Modifier
                    .clickable(enabled = state.count > 0) { showPurgeAll = true }
                    .padding(vertical = 6.dp)
            )
        }

        // 说明条：别藏着「多久会消失」这件事
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(
                text = "回收站保留 ${RecycleBinCleanupWorker.RETENTION_DAYS} 天，之后自动清除。" +
                    "共 ${state.count} 笔，占用约 ${state.approxKb} KB。",
                fontSize = 11.sp,
                color = InkMedium
            )
            // 「上次什么时候清的」是这一页唯一能证明后台任务还活着的证据。
            // 一直显示「还没清理过」也说明问题（可能是被系统限制了后台）
            state.lastCleanupAt?.let {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "上次自动清理：${Dates.monthDayTime(it)}",
                    fontSize = 11.sp,
                    color = InkWeak
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.count == 0) {
                item {
                    EmptyHint(text = "回收站是空的")
                }
            }

            items(state.records, key = { it.id }) { record ->
                RecycleCard(
                    record = record,
                    category = record.categoryId?.let { state.categoryById[it] },
                    onRestore = { viewModel.restore(record.id) },
                    onPurge = { purgeTarget = record }
                )
            }
        }
    }

    purgeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { purgeTarget = null },
            title = { Text("彻底删除后无法恢复，确定吗？", fontSize = 16.sp, color = InkStrong) },
            text = {
                Text(
                    text = "${QueryEngine.signedYuanText(target.amountCents)} · " +
                        "${state.categoryById[target.categoryId]?.name ?: "未分类"}",
                    fontSize = 14.sp,
                    color = InkMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.purge(target.id)
                    purgeTarget = null
                }) { Text("彻底删除", color = ExpenseRed) }
            },
            dismissButton = {
                TextButton(onClick = { purgeTarget = null }) { Text("取消", color = InkMedium) }
            }
        )
    }

    if (showPurgeAll) {
        AlertDialog(
            onDismissRequest = { showPurgeAll = false },
            title = { Text("清空回收站？", fontSize = 16.sp, color = InkStrong) },
            // 二次确认里必须写出条数。不写「确定要清空吗」这种话 ——
            // 那个数字才是让人停一下的东西
            text = {
                Text(
                    text = "将永久删除 ${state.count} 笔记录，无法恢复。",
                    fontSize = 14.sp,
                    color = InkMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.purgeAll()
                    showPurgeAll = false
                }) { Text("永久删除 ${state.count} 笔", color = ExpenseRed) }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeAll = false }) { Text("取消", color = InkMedium) }
            }
        )
    }
}

@Composable
private fun RecycleCard(
    record: BillRecord,
    category: Category?,
    onRestore: () -> Unit,
    onPurge: () -> Unit
) {
    AppCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(PageBg),
                contentAlignment = Alignment.Center
            ) {
                Text(text = category?.emoji ?: "❓", fontSize = 14.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = category?.name ?: "未分类",
                    fontSize = 15.sp,
                    color = if (category == null) InkWeak else InkStrong,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "删除于 ${record.deletedAt?.let { Dates.monthDayTime(it) } ?: "-"}",
                    fontSize = 11.sp,
                    color = InkMedium
                )
            }
            Text(
                text = QueryEngine.signedYuanText(record.amountCents),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = InkStrong
            )
        }

        CardDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "恢复",
                fontSize = 13.sp,
                color = BrandBlue,
                modifier = Modifier
                    .clickable(onClick = onRestore)
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "彻底删除",
                fontSize = 13.sp,
                color = ExpenseRed,
                modifier = Modifier
                    .clickable(onClick = onPurge)
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            )
        }
    }
}

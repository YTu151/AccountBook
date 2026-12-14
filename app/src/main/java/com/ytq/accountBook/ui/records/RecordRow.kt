package com.ytq.accountBook.ui.records

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ytq.accountBook.data.entity.BillRecord
import com.ytq.accountBook.data.entity.Category
import com.ytq.accountBook.data.query.QueryEngine
import com.ytq.accountBook.ui.theme.BrandBlueLight
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.theme.RefundGreen
import com.ytq.accountBook.ui.util.Dates

/**
 * 明细里的一行，固定两行、固定 64dp 高（技术方案 8.1）。
 *
 * 主显示是**商户名**（没有商户用备注，都空才退回分类名）——
 * 这条记录「是跟谁发生的」才是它的身份，分类只是属性，放第二行次级显示。
 * 这也是微信/支付宝账单的排序习惯，肌肉记忆不用重新学。
 *
 * 为什么时间放第二行最左且位置固定：第二行其余部分（分类、备注）
 * 可以很长，一截断就截掉尾巴；时间在前，永远看得到这笔记于何时。
 *
 * 为什么不做第三行：一个月几百条，多一行就是多 40% 的滚动距离。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecordRow(
    record: BillRecord,
    category: Category?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {}
) {
    val negative = record.amountCents < 0
    val amountColor = if (negative) RefundGreen else InkStrong

    // 待确认：图标用红底问号，第二行写「分类待确认」红字。
    // 这样它混在流水里也能被一眼看到，不用去另一个页面找。
    val pending = record.needsReview
    val catName = category?.name ?: "未分类"

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 图标位。待确认时换成红底问号 —— 它比 emoji 更能说明「这一条有问题」
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (pending) ExpenseRed.copy(alpha = 0.10f) else BrandBlueLight.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (pending) "?" else (category?.emoji ?: "❓"),
                fontSize = if (pending) 15.sp else 14.sp,
                color = if (pending) ExpenseRed else InkStrong
            )
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = primaryLineOf(record, catName),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (pending) ExpenseRed else InkStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Row {
                Text(
                    text = Dates.time(record.occurredAt),
                    fontSize = 12.sp,
                    color = InkMedium
                )
                val second = secondLineOf(record, pending, catName)
                if (second.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = second,
                        fontSize = 12.sp,
                        color = when {
                            pending && record.categoryId == null -> ExpenseRed
                            category == null -> InkWeak
                            else -> InkMedium
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        Text(
            text = QueryEngine.signedYuanText(record.amountCents),
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            color = amountColor
        )
    }
}

/**
 * 第一行主文字：商户优先，备注次之，都空退回分类名。
 *
 * 手动记的账常常只写了备注没写商户（「买水果」），那种就显示备注；
 * 什么都没写的，显示分类名，至少能看出来这笔是哪类的开销。
 */
private fun primaryLineOf(record: BillRecord, catName: String): String {
    val merchant = record.merchant.trim()
    val note = record.note.trim()
    return when {
        merchant.isNotEmpty() -> merchant
        note.isNotEmpty() -> note
        else -> catName
    }
}

/**
 * 第二行：时间在最左（调用方已画），后面跟分类和剩余的备注。
 *
 * 分类是次级信息但每行都要有——扫一列下来对分类的心里有数；
 * 备注只在第一行被商户占了的时候才放这里，两边都不重复。
 */
private fun secondLineOf(record: BillRecord, pending: Boolean, catName: String): String {
    if (pending && record.categoryId == null) return "分类待确认"

    val merchant = record.merchant.trim()
    val note = record.note.trim()
    val parts = mutableListOf(catName)
    // 第一行显示的是商户时，备注挪到第二行补上
    if (merchant.isNotEmpty() && note.isNotEmpty() && note != merchant) parts += note

    return parts.joinToString(" · ")
}

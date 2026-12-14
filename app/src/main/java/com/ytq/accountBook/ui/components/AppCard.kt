package com.ytq.accountBook.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ytq.accountBook.ui.theme.CardBg
import com.ytq.accountBook.ui.theme.DividerColor
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak

/**
 * 卡片体系只有三种语义（技术方案 11）：
 * - 汇总卡：没有卡头，直接放数字
 * - 容器卡：有卡头（日期/分组名），内部细线分隔
 * - 消息卡：不对称圆角（小助手回答用）
 *
 * 形状统一 16dp 圆角，卡间距 10dp。全部做成一样的白块会糊成一片，
 * 所以「有没有卡头」和「圆角对不对称」这两个信号必须留着。
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardBg),
        content = content
    )
}

/**
 * 容器卡的卡头。左标题、右小计，高度固定 40dp。
 * 高度固定很重要：有卡头和没卡头的卡片并排时，内容起点才对得齐。
 */
@Composable
fun CardHeader(
    title: String,
    subtitle: String? = null,
    trailing: String? = null,
    trailingColor: Color = InkStrong,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
            color = InkStrong
        )
        if (subtitle != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = subtitle,
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = InkMedium
            )
        }
        Spacer(Modifier.weight(1f))
        if (trailing != null) {
            Text(
                text = trailing,
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = trailingColor
            )
        }
    }
}

/**
 * 卡内分割线。左右各缩进 14dp —— 顶到卡片边缘的线会把一张卡切成两张。
 */
@Composable
fun CardDivider(startPadding: Dp = 14.dp, endPadding: Dp = 14.dp) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.width(startPadding))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(0.5.dp)
                .background(DividerColor)
        )
        Spacer(Modifier.width(endPadding))
    }
}

/**
 * 空态。不做插图，一句话 + 一个动作就够。
 * [hint] 是第二行小字，用于补一句「为什么会空」的对照信息（例如近 6 个月的峰值）。
 */
@Composable
fun EmptyHint(
    text: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = text,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = InkMedium
        )
        if (hint != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = hint,
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = InkWeak
            )
        }
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            action()
        }
    }
}

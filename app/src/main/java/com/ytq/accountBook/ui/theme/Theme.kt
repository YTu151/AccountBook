package com.ytq.accountBook.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = BrandBlueLight,
    onPrimaryContainer = BrandBlueDark,
    secondary = InkMedium,
    onSecondary = Color.White,
    background = PageBg,
    onBackground = InkStrong,
    surface = CardBg,
    onSurface = InkStrong,
    surfaceVariant = Color(0xFFF1F3F6),
    onSurfaceVariant = InkMedium,
    outline = DividerColor,
    outlineVariant = DividerColor,
    error = ExpenseRed,
    onError = Color.White
)

/**
 * 固定浅色主题。
 *
 * 关掉 Material You 动态取色：它从壁纸吸色，主色会随壁纸变，
 * 个人工具需要稳定的视觉，不能让换张壁纸就认不出这个 App。
 * 也不跟系统深色模式 —— 记账时看数字，深色底不如白底清楚。
 */
@Composable
fun AccountBookTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = Typography,
        content = content
    )
}

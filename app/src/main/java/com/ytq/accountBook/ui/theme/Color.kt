package com.ytq.accountBook.ui.theme

import androidx.compose.ui.graphics.Color

// ——— 品牌色：清爽蓝 ———
val BrandBlue = Color(0xFF2563EB)
val BrandBlueDark = Color(0xFF1D4ED8)
val BrandBlueLight = Color(0xFFDBEAFE)

// ——— 语义色：异常红 / 退款绿 ———
// 红色只给异常（待确认、超支），不给日常支出金额，理由见技术方案 8.11
val ExpenseRed = Color(0xFFE5484D)
val RefundGreen = Color(0xFF12B76A)

// ——— 中性色 ———
val InkStrong = Color(0xFF111827)
val InkMedium = Color(0xFF6B7280)
val InkWeak = Color(0xFF9CA3AF)
val PageBg = Color(0xFFF6F7F9)
val CardBg = Color(0xFFFFFFFF)
val DividerColor = Color(0xFFEDEFF2)

// ——— 图表系列色 ———
// 固定 7 色 + 两个灰。顺序就是扇区顺序（金额降序），
// 所以「第一名永远是蓝的」。分类换名次时颜色会跟着变，
// 但图例就在旁边，不会认错。
//
// 为什么不用分类自己的颜色：22 个分类要 22 个色，一定会有两三个长得像的；
// 而图上最多 8 瓣，8 个色可以做到两两可辨。
val ChartPalette = listOf(
    Color(0xFF2563EB), // 蓝
    Color(0xFFF59E0B), // 橙
    Color(0xFF10B981), // 绿
    Color(0xFF8B5CF6), // 紫
    Color(0xFFEC4899), // 粉
    Color(0xFF06B6D4), // 青
    Color(0xFFF43F5E)  // 玫红
)

/** 「其他」：被挤出前 7 名的合并瓣。浅灰，明确表示「这不是一个真实分类」 */
val ChartOther = Color(0xFFCBD5E1)

/**
 * 「未分类」：比「其他」深一档。
 * 两者都是灰，但一个有 17% 的面积、一个只有 3%，如果颜色只差一点点，
 * 你会分不清哪个是「待处理」哪个是「聚合桶」—— 而这两件事要做的动作完全不同。
 */
val ChartUnclassified = Color(0xFF64748B)

/** 排行里第 8 名往后：它们没进环形图，条形也用灰的，让两处口径一眼能对上 */
val ChartRankRest = Color(0xFFDDE1E6)

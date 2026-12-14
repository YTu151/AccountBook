package com.ytq.accountBook.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ytq.accountBook.ui.category.CategoryManageScreen
import com.ytq.accountBook.ui.data.DataPortScreen
import com.ytq.accountBook.ui.edit.RecordEditScreen
import com.ytq.accountBook.ui.importer.AiSettingsScreen
import com.ytq.accountBook.ui.importer.ImportScreen
import com.ytq.accountBook.ui.assistant.AssistantScreen
import com.ytq.accountBook.ui.memory.MemoryScreen
import com.ytq.accountBook.ui.pending.PendingScreen
import com.ytq.accountBook.ui.recycle.RecycleBinScreen
import com.ytq.accountBook.ui.records.RecordsIntent
import com.ytq.accountBook.ui.records.RecordsIntentBus
import com.ytq.accountBook.ui.records.RecordsScreen
import com.ytq.accountBook.ui.rules.MerchantRuleScreen
import com.ytq.accountBook.ui.screen.MineScreen
import com.ytq.accountBook.ui.stats.StatsScreen
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.CardBg
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.PageBg
import java.time.YearMonth

/**
 * 四个一级目的地。
 *
 * 为什么「记一笔」不是 Tab：这个 App 的主路径是自动抓支付通知，
 * 手记只是兜底。兜底动作不该占（也占不到）拇指最顺的位置，
 * 所以它是明细页右上角的一个 + ，不是一个 Tab。
 */
sealed class Dest(val route: String, val label: String, val emoji: String) {
    data object Records : Dest("records", "明细", "📋")
    data object Stats : Dest("stats", "统计", "📊")
    data object Assistant : Dest("assistant", "小助手", "💬")
    data object Mine : Dest("mine", "我的", "👤")
}

private val bottomDests = listOf(Dest.Records, Dest.Stats, Dest.Assistant, Dest.Mine)
private val bottomRoutes = bottomDests.map { it.route }.toSet()

object Routes {
    /**
     * fromId 是可选参数：不带 = 空白记一笔，带上 = 复制那一条。
     * 用可选参数而不是两个路由，是因为它们进的是**同一个页面**，
     * 页面里只有一个分支（isNew），没必要让导航层也分叉
     */
    const val ADD_RECORD = "add_record?fromId={fromId}"
    const val EDIT_RECORD = "edit_record/{recordId}"
    const val RECYCLE_BIN = "recycle_bin"
    const val CATEGORY_MANAGE = "category_manage"
    const val DATA_PORT = "data_port"
    const val IMPORT_BILLS = "import_bills"
    const val AI_SETTINGS = "ai_settings"
    const val MERCHANT_RULES = "merchant_rules"
    const val PENDING = "pending"
    const val MEMORY = "assistant_memory"

    fun addRecord(fromId: Long? = null): String =
        if (fromId == null) "add_record" else "add_record?fromId=$fromId"

    fun editRecord(id: Long): String = "edit_record/$id"
}

@Composable
fun AppRoot() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // 只有一级页面显示底栏。记一笔、改一笔、回收站都是「进去做完就出来」的页面，
    // 底下挂一条导航栏会让人误以为还能直接切走、改到一半就丢了
    val showBottomBar = currentRoute == null || currentRoute in bottomRoutes

    Scaffold(
        containerColor = PageBg,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = CardBg, tonalElevation = 0.dp) {
                    bottomDests.forEach { dest ->
                        NavigationBarItem(
                            selected = currentRoute == dest.route,
                            onClick = {
                                if (currentRoute == dest.route) return@NavigationBarItem
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.startDestinationId) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Text(text = dest.emoji, fontSize = 18.sp) },
                            label = { Text(text = dest.label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = BrandBlue,
                                selectedTextColor = BrandBlue,
                                indicatorColor = PageBg,
                                unselectedIconColor = InkMedium,
                                unselectedTextColor = InkMedium
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Dest.Records.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Dest.Records.route) {
                RecordsScreen(
                    onAddRecord = { navController.navigate(Routes.addRecord()) },
                    onOpenRecord = { id -> navController.navigate(Routes.editRecord(id)) },
                    onCopyRecord = { id -> navController.navigate(Routes.addRecord(id)) },
                    onOpenPending = { navController.navigate(Routes.PENDING) }
                )
            }
            composable(Dest.Stats.route) {
                StatsScreen(
                    onAddRecord = { navController.navigate(Routes.addRecord()) },
                    onOpenCategory = { month, from, to, categoryId, unclassified ->
                        // 先投递条件，再切 Tab。用「切 Tab」而不是压一个新页面：
                        // 底栏仍然高亮「明细」，按返回键也不会退到一个「假的统计页」
                        RecordsIntentBus.send(
                            RecordsIntent(
                                // 月档带年月（明细页保留月份导航）；周/年档带自定义区间
                                month = from?.let { YearMonth.from(it) } ?: month,
                                categoryId = categoryId,
                                unclassifiedOnly = unclassified,
                                customFrom = from,
                                customTo = to
                            )
                        )
                        navController.navigate(Dest.Records.route) {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable(Dest.Assistant.route) {
                AssistantScreen(
                    onOpenRecords = {
                        navController.navigate(Dest.Records.route) {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable(Dest.Mine.route) {
                MineScreen(
                    onOpenRecycle = { navController.navigate(Routes.RECYCLE_BIN) },
                    onOpenCategories = { navController.navigate(Routes.CATEGORY_MANAGE) },
                    onOpenDataPort = { navController.navigate(Routes.DATA_PORT) },
                    onOpenImport = { navController.navigate(Routes.IMPORT_BILLS) },
                    onOpenAiSettings = { navController.navigate(Routes.AI_SETTINGS) },
                    onOpenRules = { navController.navigate(Routes.MERCHANT_RULES) },
                    onOpenPending = { navController.navigate(Routes.PENDING) },
                    onOpenMemory = { navController.navigate(Routes.MEMORY) }
                )
            }

            composable(
                route = Routes.ADD_RECORD,
                arguments = listOf(navArgument("fromId") { type = NavType.LongType; defaultValue = 0L })
            ) {
                RecordEditScreen(onDone = { navController.popBackStack() })
            }
            composable(
                route = Routes.EDIT_RECORD,
                arguments = listOf(navArgument("recordId") { type = NavType.LongType })
            ) {
                RecordEditScreen(onDone = { navController.popBackStack() })
            }
            composable(Routes.RECYCLE_BIN) {
                RecycleBinScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.CATEGORY_MANAGE) {
                CategoryManageScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.DATA_PORT) {
                DataPortScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.IMPORT_BILLS) {
                ImportScreen(
                    onBack = { navController.popBackStack() },
                    onOpenPending = { navController.navigate(Routes.PENDING) },
                    onOpenAiSettings = { navController.navigate(Routes.AI_SETTINGS) }
                )
            }
            composable(Routes.AI_SETTINGS) {
                AiSettingsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.MERCHANT_RULES) {
                MerchantRuleScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.PENDING) {
                PendingScreen(
                    onBack = { navController.popBackStack() },
                    onOpenRecord = { id -> navController.navigate(Routes.editRecord(id)) }
                )
            }
            composable(Routes.MEMORY) {
                MemoryScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, desc: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = com.ytq.accountBook.ui.theme.InkStrong
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = desc,
            style = MaterialTheme.typography.bodyMedium,
            color = InkMedium,
            textAlign = TextAlign.Center
        )
    }
}

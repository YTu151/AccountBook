package com.ytq.accountBook.ui.importer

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ytq.accountBook.ui.components.AppCard
import com.ytq.accountBook.ui.components.CardHeader
import com.ytq.accountBook.ui.theme.BrandBlue
import com.ytq.accountBook.ui.theme.ExpenseRed
import com.ytq.accountBook.ui.theme.InkMedium
import com.ytq.accountBook.ui.theme.InkStrong
import com.ytq.accountBook.ui.theme.InkWeak
import com.ytq.accountBook.ui.theme.PageBg
import com.ytq.accountBook.ui.util.Dates

/**
 * AI 设置（P4）。
 *
 * 三个字段都摆出来而不是只留 key：DeepSeek 换域名、或你想接一个
 * 本地跑的兼容接口（Ollama、one-api）时，不用改代码重新编译。
 */
@Composable
fun AiSettingsScreen(
    onBack: () -> Unit,
    viewModel: AiSettingsViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var revealKey by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }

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
                    text = "AI 设置",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkStrong
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(52.dp))
            }

            AppCard {
                CardHeader(title = "API Key")
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    OutlinedTextField(
                        value = state.apiKey,
                        onValueChange = viewModel::setApiKey,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("sk-...", fontSize = 13.sp, color = InkWeak) },
                        visualTransformation = if (revealKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            Text(
                                text = if (revealKey) "隐藏" else "显示",
                                fontSize = 12.sp,
                                color = BrandBlue,
                                modifier = Modifier
                                    .clickable { revealKey = !revealKey }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BrandBlue,
                            unfocusedBorderColor = InkWeak.copy(alpha = 0.4f)
                        )
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "key 只存在这台手机的数据库里，不进备份文件 —— " +
                            "备份会被你分享给别人，key 不能跟着走。",
                        fontSize = 11.sp,
                        color = InkWeak
                    )
                    if (!state.hasKey) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "不填也能用：导入照常，认不出的落待确认，只是每一笔都要你点。",
                            fontSize = 11.sp,
                            color = InkMedium
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            AppCard {
                CardHeader(title = "接口")
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Field(
                        label = "Base URL",
                        value = state.baseUrl,
                        placeholder = "https://api.deepseek.com",
                        onChange = viewModel::setBaseUrl
                    )
                    Spacer(Modifier.height(10.dp))
                    Field(
                        label = "模型",
                        value = state.model,
                        placeholder = "deepseek-chat",
                        onChange = viewModel::setModel
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "换成 one-api / Ollama 之类的兼容接口时，填到 /v1 之前那一段就行。",
                        fontSize = 11.sp,
                        color = InkWeak
                    )
                }
                Spacer(Modifier.height(6.dp))
            }

            state.testResult?.let { msg ->
                AppCard {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            color = if (state.testOk) BrandBlue else ExpenseRed
                        )
                    }
                }
            }

            state.lastCallAt?.let {
                Text(
                    text = "上次成功调用：${Dates.monthDayTime(it)}",
                    fontSize = 11.sp,
                    color = InkWeak,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton(
                    text = if (state.testing) "测试中…" else "测试连接",
                    primary = false,
                    enabled = !state.testing && state.hasKey,
                    modifier = Modifier.weight(1f),
                    onClick = viewModel::test
                )
                ActionButton(
                    text = "保存",
                    primary = true,
                    enabled = state.canSave && !state.loading,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        viewModel.save { msg ->
                            toast = msg
                        }
                    }
                )
            }

            toast?.let {
                Text(
                    text = it,
                    fontSize = 12.sp,
                    color = BrandBlue,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    placeholder: String,
    onChange: (String) -> Unit
) {
    Column {
        Text(text = label, fontSize = 11.sp, color = InkWeak)
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(placeholder, fontSize = 13.sp, color = InkWeak) },
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = BrandBlue,
                unfocusedBorderColor = InkWeak.copy(alpha = 0.4f)
            )
        )
    }
}

@Composable
private fun ActionButton(
    text: String,
    primary: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val color = when {
        !enabled -> InkWeak
        primary -> BrandBlue
        else -> InkMedium
    }
    Text(
        text = text,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        color = color,
        modifier = modifier
            .border(1.dp, color.copy(alpha = if (enabled) 1f else 0.4f), RoundedCornerShape(12.dp))
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 13.dp),
        textAlign = TextAlign.Center
    )
}

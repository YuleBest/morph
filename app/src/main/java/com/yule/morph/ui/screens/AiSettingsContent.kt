package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.yule.morph.agent.data.AiSettingsRepository
import com.yule.morph.agent.net.OkHttpHttpTransport
import com.yule.morph.agent.provider.OpenAiCompatibleProvider
import com.yule.morph.ui.components.AppOptionSheet
import com.yule.morph.ui.components.M3SectionHeader
import com.yule.morph.ui.components.M3SegmentedChoiceItem
import com.yule.morph.ui.components.M3SegmentedSwitchItem
import com.yule.morph.ui.components.OptionPickerRequest
import kotlinx.coroutines.launch

@Composable
internal fun AiSettingsPanel(onOpenAgent: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val providerId by AiSettingsRepository.providerId.collectAsState()
    val baseUrl by AiSettingsRepository.baseUrl.collectAsState()
    val model by AiSettingsRepository.model.collectAsState()
    val autoExecute by AiSettingsRepository.autoExecuteJobs.collectAsState()
    val networkDisabled by AiSettingsRepository.networkDisabled.collectAsState()
    val processDefaultExpanded by AiSettingsRepository.processDefaultExpanded.collectAsState()
    val hasApiKey by AiSettingsRepository.hasApiKey.collectAsState()

    var apiKeyText by remember { mutableStateOf(AiSettingsRepository.apiKey() ?: "") }
    var keyVisible by rememberSaveable { mutableStateOf(false) }
    var pickerRequest by remember { mutableStateOf<OptionPickerRequest?>(null) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf<Boolean?>(null) }

    val preset = AiSettingsRepository.providerPresets.firstOrNull { it.id == providerId }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(18.dp)
            ) {
                Text("BYOK · 自备密钥联网助手", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "只在你在 AI 助手中主动发起请求时联网，且只连接下方你配置的接口地址。文件格式转换、解压与单位换算本身完全离线，不使用 AI 时零联网。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                )
            }
        }

        M3SectionHeader("服务商与密钥")

        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            M3SegmentedChoiceItem(
                index = 0,
                count = 1,
                title = "服务商模板",
                selectedLabel = preset?.label ?: "自定义",
                summary = "选择模板会自动填入 Base URL 与推荐模型名，模型名也可自由修改",
                onClick = {
                    val options = AiSettingsRepository.providerPresets
                    pickerRequest = OptionPickerRequest(
                        title = "选择服务商模板",
                        options = options.map { it.label },
                        selectedIndex = options.indexOfFirst { it.id == providerId }.coerceAtLeast(0),
                        onSelect = { idx -> options.getOrNull(idx)?.let { AiSettingsRepository.selectProviderPreset(it) } }
                    )
                }
            )
        }

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = apiKeyText,
                onValueChange = { new ->
                    apiKeyText = new
                    val ok = AiSettingsRepository.setApiKey(new)
                    if (!ok) Toast.makeText(context, "系统密钥库写入失败，未能保存 Key", Toast.LENGTH_SHORT).show()
                },
                label = { Text("API Key（本机 Keystore 加密保存）") },
                singleLine = true,
                visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    TextButton(onClick = { keyVisible = !keyVisible }) {
                        Text(if (keyVisible) "隐藏" else "显示", style = MaterialTheme.typography.labelMedium)
                    }
                },
                supportingText = {
                    Text(if (hasApiKey || apiKeyText.isNotBlank()) "已加密保存在本机，不会用于连接非配置接口" else "尚未填写 Key")
                },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = baseUrl,
                onValueChange = { AiSettingsRepository.setBaseUrl(it) },
                label = { Text("Base URL（OpenAI 兼容接口）") },
                singleLine = true,
                placeholder = { Text("https://api.example.com/v1") },
                supportingText = { Text("支持填到 /v1 或直接填完整 /chat/completions 地址；需 https://") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = model,
                onValueChange = { AiSettingsRepository.setModel(it) },
                label = { Text("模型名称（model）") },
                singleLine = true,
                placeholder = { Text("例如 deepseek-chat") },
                modifier = Modifier.fillMaxWidth()
            )

            if (!preset?.modelSuggestions.isNullOrEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    preset?.modelSuggestions.orEmpty().forEach { m ->
                        FilterChip(
                            selected = model == m,
                            onClick = { AiSettingsRepository.setModel(m) },
                            label = { Text(m, maxLines = 1) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    enabled = !testing,
                    onClick = {
                        scope.launch {
                            testing = true
                            testResult = null
                            testOk = null
                            val r = OpenAiCompatibleProvider(OkHttpHttpTransport())
                                .testConnection(baseUrl, apiKeyText, model)
                            testOk = r.ok
                            testResult = r.message
                            testing = false
                        }
                    }
                ) {
                    if (testing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(if (testing) "正在连接…" else "测试连接")
                }
                if (apiKeyText.isNotEmpty()) {
                    TextButton(onClick = {
                        AiSettingsRepository.clearApiKey()
                        apiKeyText = ""
                        testResult = null
                        Toast.makeText(context, "已清除本机保存的 API Key", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("清除密钥")
                    }
                }
            }

            if (testResult != null) {
                Text(
                    text = testResult.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (testOk == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
        }

        M3SectionHeader("执行与联网控制")

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            M3SegmentedSwitchItem(
                index = 0,
                count = 3,
                title = "自动执行转换任务",
                summary = if (autoExecute) "已开启：预检通过后直接入队，不再弹方案确认卡" else "默认关闭：AI 提交转换前会弹确认卡，由你把关",
                checked = autoExecute,
                onCheckedChange = { AiSettingsRepository.setAutoExecuteJobs(it) }
            )
            M3SegmentedSwitchItem(
                index = 1,
                count = 3,
                title = "禁用 AI 联网",
                summary = if (networkDisabled) "当前已禁止 AI 一切网络请求（本地转换不受影响）" else "开启后 AI 所有请求会在本地直接拦截，随时可关回",
                checked = networkDisabled,
                onCheckedChange = { AiSettingsRepository.setNetworkDisabled(it) }
            )
            M3SegmentedSwitchItem(
                index = 2,
                count = 3,
                title = "思考与工具过程默认展开",
                summary = if (processDefaultExpanded) "默认展开显示思考与工具调用过程（仍可手动折叠）" else "默认折叠成小卡片，保持界面干净；点击卡片可临时展开查看",
                checked = processDefaultExpanded,
                onCheckedChange = { AiSettingsRepository.setProcessDefaultExpanded(it) }
            )
        }

        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.size(8.dp))
                Text("数据流向说明", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "• 默认只向你的模型接口发送：对话文字、文件名/格式/大小等元数据、工具结果。\n" +
                    "• 不会上传你的图片、视频、PDF 或压缩包原始二进制文件给模型。\n" +
                    "• 模型接口地址与 Key 完全由你掌控，Morph 没有任何自建中转服务器。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onOpenAgent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("进入 AI 助手")
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    AppOptionSheet(request = pickerRequest, onDismiss = { pickerRequest = null })
}

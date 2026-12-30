package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yule.morph.agent.core.AgentRunController
import com.yule.morph.agent.core.ToolPermissionMode
import com.yule.morph.agent.core.NETWORK_TOOL_NAMES
import com.yule.morph.agent.data.AiSettingsRepository
import com.yule.morph.agent.data.ProviderProfile
import com.yule.morph.agent.net.OkHttpHttpTransport
import com.yule.morph.agent.provider.FetchedModel
import com.yule.morph.agent.provider.ModelCatalogFetcher
import com.yule.morph.agent.provider.ModelCatalogParser
import com.yule.morph.agent.provider.OpenAiCompatibleProvider
import com.yule.morph.ui.components.AppOptionSheet
import com.yule.morph.ui.components.M3SectionHeader
import com.yule.morph.ui.components.M3SegmentedChoiceItem
import com.yule.morph.ui.components.M3SegmentedControl
import com.yule.morph.ui.components.M3SegmentedSwitchItem
import com.yule.morph.ui.components.OptionPickerRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun presetLabelOf(presetId: String): String =
    AiSettingsRepository.providerPresets.firstOrNull { it.id == presetId }?.label ?: presetId

private fun effortLabel(e: String): String = when (e) {
    "" -> "默认"
    "none" -> "关闭"
    "minimal" -> "极简"
    "low" -> "低"
    "medium" -> "中"
    "high" -> "高"
    "xhigh" -> "超高"
    "max" -> "最高"
    else -> e
}

private fun compactTokens(v: Int): String = when {
    v <= 0 -> "未知"
    v >= 1_000_000 && v % 1_000_000 == 0 -> "${v / 1_000_000}M"
    v >= 1_000 -> "${v / 1000}K"
    else -> v.toString()
}

@Composable
internal fun AiSettingsPanel(onOpenAgent: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val profiles by AiSettingsRepository.profiles.collectAsState()
    val activeProfileId by AiSettingsRepository.activeProfileId.collectAsState()
    val defaultProfileId by AiSettingsRepository.defaultProfileId.collectAsState()
    val autoExecute by AiSettingsRepository.autoExecuteJobs.collectAsState()
    val networkDisabled by AiSettingsRepository.networkDisabled.collectAsState()
    val processDefaultExpanded by AiSettingsRepository.processDefaultExpanded.collectAsState()
    val customPrompt by AiSettingsRepository.customSystemPrompt.collectAsState()
    val toolPerms by AiSettingsRepository.toolPermissions.collectAsState()
    val immersiveEnabled by AiSettingsRepository.immersiveScrollEnabled.collectAsState()
    val immersiveTopBar by AiSettingsRepository.immersiveHideTopBar.collectAsState()
    val immersiveInput by AiSettingsRepository.immersiveHideInput.collectAsState()
    val immersiveBottomBar by AiSettingsRepository.immersiveHideBottomBar.collectAsState()
    val networkToolsVisible by AiSettingsRepository.networkToolsVisible.collectAsState()
    val reasoningDefaultExpanded by AiSettingsRepository.reasoningDefaultExpanded.collectAsState()
    val agentBottomTabEnabled by AiSettingsRepository.agentBottomTabEnabled.collectAsState()
    val showBackToBottomButton by AiSettingsRepository.showBackToBottomButton.collectAsState()

    var editingId by rememberSaveable { mutableStateOf(activeProfileId) }
    LaunchedEffect(activeProfileId, profiles) {
        if (profiles.none { it.id == editingId }) editingId = activeProfileId
    }

    val editProfile: ProviderProfile = profiles.firstOrNull { it.id == editingId }
        ?: profiles.firstOrNull { it.id == activeProfileId }
        ?: return
    val activeProfile: ProviderProfile = profiles.firstOrNull { it.id == activeProfileId } ?: editProfile
    val defaultProfile: ProviderProfile = profiles.firstOrNull { it.id == defaultProfileId } ?: activeProfile

    var apiKeyText by remember(editProfile.id) { mutableStateOf(AiSettingsRepository.apiKeyFor(editProfile.id) ?: "") }
    var keyVisible by rememberSaveable { mutableStateOf(false) }
    var pickerRequest by remember { mutableStateOf<OptionPickerRequest?>(null) }
    var testing by remember(editProfile.id) { mutableStateOf(false) }
    var testResult by remember(editProfile.id) { mutableStateOf<String?>(null) }
    var testOk by remember(editProfile.id) { mutableStateOf<Boolean?>(null) }
    var manualModelText by remember(editProfile.id) { mutableStateOf("") }
    var deleteConfirmOpen by remember { mutableStateOf(false) }

    // Model fetch sheet state
    var fetchOpen by remember { mutableStateOf(false) }
    var fetchTargetId by remember { mutableStateOf("") }
    var fetchLoading by remember { mutableStateOf(false) }
    var fetchError by remember { mutableStateOf<String?>(null) }
    var fetchMetaLoading by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<FetchedModel>>(emptyList()) }
    var fetchSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var fetchSearch by remember { mutableStateOf("") }
    var sheetManualText by remember { mutableStateOf("") }

    fun launchModelFetch(target: ProviderProfile) {
        fetchOpen = true
        fetchTargetId = target.id
        fetchLoading = true
        fetchError = null
        fetchMetaLoading = false
        fetchedModels = emptyList()
        fetchSelected = target.candidates.map { it.id }.toSet()
        fetchSearch = ""
        sheetManualText = ""
        scope.launch {
            val key = AiSettingsRepository.apiKeyFor(target.id).orEmpty()
            val fetcher = ModelCatalogFetcher(OkHttpHttpTransport())
            val res = fetcher.fetchProviderModels(target.baseUrl, key, AgentRunController())
            if (res.ok) {
                fetchedModels = res.models
                val fetchedIds = res.models.map { it.id }.toSet()
                val pre = target.candidates.map { it.id }.filter { it in fetchedIds }.toSet()
                fetchSelected = when {
                    pre.isNotEmpty() -> pre
                    target.model in fetchedIds -> setOf(target.model)
                    else -> emptySet()
                }
                fetchLoading = false
                // Best-effort anonymous metadata enrichment for entries lacking limits/efforts.
                fetchMetaLoading = true
                val enrichedPair = withContext(Dispatchers.IO) {
                    runCatching { fetcher.enrichWithPublicCatalog(res.models, target.presetId, AgentRunController()) }
                        .getOrDefault(res.models to false)
                }
                if (fetchTargetId == target.id) {
                    fetchedModels = enrichedPair.first
                    fetchMetaLoading = false
                }
            } else {
                fetchError = res.error ?: "拉取失败"
                fetchedModels = emptyList()
                fetchSelected = emptySet()
                fetchLoading = false
            }
        }
    }

    var paramContextText by remember(activeProfile.id, activeProfile.model) {
        mutableStateOf(if (activeProfile.contextWindow > 0) activeProfile.contextWindow.toString() else "")
    }
    var paramOutputText by remember(activeProfile.id, activeProfile.model) {
        mutableStateOf(if (activeProfile.maxOutputTokens > 0) activeProfile.maxOutputTokens.toString() else "")
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(18.dp)
            ) {
                Text("Morph Agent · BYOK 自备密钥", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "可同时保存多个服务商模板（如 DeepSeek、Kimi），随时切换；同一时间只启用一个供应商。只在主动对话、测试连接或拉取模型时联网。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                )
            }
        }

        M3SectionHeader("服务商档案（单选启用）")

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            profiles.forEach { p ->
                val isActive = p.id == activeProfileId
                val isEditing = p.id == editProfile.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            when {
                                isActive -> MaterialTheme.colorScheme.secondaryContainer
                                isEditing -> MaterialTheme.colorScheme.surfaceContainerHigh
                                else -> MaterialTheme.colorScheme.surfaceBright
                            }
                        )
                        .clickable { editingId = p.id }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isActive,
                        onClick = {
                            AiSettingsRepository.setActiveProfile(p.id)
                            editingId = p.id
                        }
                    )
                    Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            text = p.name + if (p.id == defaultProfileId) "（默认）" else "",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${presetLabelOf(p.presetId)} · ${p.model.ifBlank { "未设模型" }} · ${if (AiSettingsRepository.profileHasApiKey(p.id)) "已存 Key" else "未填 Key"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!isActive) {
                        TextButton(onClick = {
                            AiSettingsRepository.setActiveProfile(p.id)
                            editingId = p.id
                        }) { Text("启用") }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = {
                    val options = AiSettingsRepository.providerPresets
                    pickerRequest = OptionPickerRequest(
                        title = "选择要添加的服务商模板",
                        options = options.map { it.label },
                        selectedIndex = 0,
                        onSelect = { idx ->
                            options.getOrNull(idx)?.let { preset ->
                                val added = AiSettingsRepository.addProfileFromPreset(preset)
                                editingId = added.id
                            }
                        }
                    )
                }) {
                    Text("添加服务商")
                }
                if (profiles.size > 1) {
                    TextButton(onClick = { deleteConfirmOpen = true }) {
                        Text("删除当前档案", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Text(
                text = "圆点表示当前唯一启用的供应商；点击卡片可编辑该档案的 Key、地址与候选模型。各档案 Key 独立加密保存。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        M3SectionHeader("编辑档案：${editProfile.name}")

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
                value = editProfile.name,
                onValueChange = { v -> AiSettingsRepository.updateProfile(editProfile.id) { it.copy(name = v.take(40)) } },
                label = { Text("档案名称（方便自己区分）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = apiKeyText,
                onValueChange = { new ->
                    apiKeyText = new
                    val ok = AiSettingsRepository.setApiKeyFor(editProfile.id, new)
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
                    Text(if (apiKeyText.isNotBlank()) "已加密保存在本机档案「${editProfile.name}」下" else "尚未填写 Key")
                },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = editProfile.baseUrl,
                onValueChange = { v -> AiSettingsRepository.updateProfile(editProfile.id) { it.copy(baseUrl = v.trim()) } },
                label = { Text("Base URL（OpenAI 兼容接口）") },
                singleLine = true,
                placeholder = { Text("https://api.example.com/v1") },
                supportingText = { Text("支持填到 /v1、根域名或直接填完整 /chat/completions 地址；需 https://") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = editProfile.model,
                onValueChange = { AiSettingsRepository.setModelForProfile(editProfile.id, it) },
                label = { Text("当前模型名称（model）") },
                singleLine = true,
                placeholder = { Text("例如 deepseek-chat，或点下方拉取") },
                modifier = Modifier.fillMaxWidth()
            )

            if (editProfile.candidates.isNotEmpty()) {
                Text("候选模型（点击设为当前模型，× 移出候选）：", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    editProfile.candidates.chunked(2).forEach { rowCands ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            rowCands.forEach { c ->
                                FilterChip(
                                    selected = editProfile.model == c.id,
                                    onClick = { AiSettingsRepository.setModelForProfile(editProfile.id, c.id) },
                                    label = { Text(c.label.ifBlank { c.id }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "移除候选 ${c.id}",
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { AiSettingsRepository.removeCandidateModel(editProfile.id, c.id) }
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowCands.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = manualModelText,
                    onValueChange = { manualModelText = it },
                    label = { Text("手动添加候选模型 ID") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    val m = manualModelText.trim()
                    if (m.isNotEmpty()) {
                        AiSettingsRepository.addCandidateModel(editProfile.id, m)
                        manualModelText = ""
                        Toast.makeText(context, "已加入候选模型：$m", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("添加") }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = { launchModelFetch(editProfile) }) {
                    Text("拉取模型")
                }
                Button(
                    enabled = !testing,
                    onClick = {
                        scope.launch {
                            testing = true
                            testResult = null
                            testOk = null
                            val r = OpenAiCompatibleProvider(OkHttpHttpTransport())
                                .testConnection(editProfile.baseUrl, apiKeyText, editProfile.model)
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
                    Text(if (testing) "测试中…" else "测试连接")
                }
                if (apiKeyText.isNotEmpty()) {
                    TextButton(onClick = {
                        AiSettingsRepository.clearApiKeyFor(editProfile.id)
                        apiKeyText = ""
                        testResult = null
                        Toast.makeText(context, "已清除该档案的 API Key", Toast.LENGTH_SHORT).show()
                    }) { Text("清除 Key") }
                }
            }

            Text(
                text = "「拉取模型」会请求该接口的 /models 端点并弹出勾选面板；即使服务商不支持 /models 也不影响手动填模型使用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (testResult != null) {
                Text(
                    text = testResult.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (testOk == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
        }

        M3SectionHeader("默认供应商与默认模型")

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            M3SegmentedChoiceItem(
                index = 0,
                count = 2,
                title = "默认供应商",
                selectedLabel = defaultProfile.name,
                summary = "同时作为当前唯一启用的供应商",
                onClick = {
                    pickerRequest = OptionPickerRequest(
                        title = "选择默认供应商",
                        options = profiles.map { p -> "${p.name}（${presetLabelOf(p.presetId)}）" },
                        selectedIndex = profiles.indexOfFirst { it.id == defaultProfile.id }.coerceAtLeast(0),
                        onSelect = { idx -> profiles.getOrNull(idx)?.let { AiSettingsRepository.setDefaultProvider(it.id) } }
                    )
                }
            )
            val defaultCandidates = (defaultProfile.candidates.map { it.id } + listOf(defaultProfile.defaultModel, defaultProfile.model))
                .filter { it.isNotBlank() }.distinct()
            M3SegmentedChoiceItem(
                index = 1,
                count = 2,
                title = "默认模型",
                selectedLabel = defaultProfile.defaultModel.ifBlank { defaultProfile.model },
                summary = "从默认供应商的候选模型里挑选默认项，会同步设为当前模型",
                onClick = {
                    if (defaultCandidates.isEmpty()) {
                        Toast.makeText(context, "请先在候选模型中添加模型，或手动填写模型 ID", Toast.LENGTH_SHORT).show()
                    } else {
                        pickerRequest = OptionPickerRequest(
                            title = "选择默认模型（${defaultProfile.name}）",
                            options = defaultCandidates,
                            selectedIndex = defaultCandidates.indexOf(defaultProfile.defaultModel).coerceAtLeast(0),
                            onSelect = { idx -> defaultCandidates.getOrNull(idx)?.let { AiSettingsRepository.setDefaultModelForProfile(defaultProfile.id, it) } }
                        )
                    }
                }
            )
        }

        M3SectionHeader("模型参数（当前启用：${activeProfile.model}）")

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text("思考程度（快捷切换也会显示在对话输入区上方）", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                val effortOptions = (if (activeProfile.reasoningEfforts.isNotEmpty()) activeProfile.reasoningEfforts else listOf("none", "low", "medium", "high"))
                    .distinct()
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = activeProfile.reasoningEffort.isBlank(),
                        onClick = { AiSettingsRepository.setReasoningEffort("") },
                        label = { Text("默认不指定") }
                    )
                    effortOptions.forEach { e ->
                        FilterChip(
                            selected = activeProfile.reasoningEffort == e,
                            onClick = { AiSettingsRepository.setReasoningEffort(e) },
                            label = { Text("${effortLabel(e)} ($e)") }
                        )
                    }
                }
                if (activeProfile.reasoningEfforts.isNotEmpty()) {
                    Text(
                        text = "该模型支持的档位来自 /models 或公开模型目录：${activeProfile.reasoningEfforts.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            OutlinedTextField(
                value = paramContextText,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(9)
                    paramContextText = digits
                    AiSettingsRepository.setContextWindow(digits.toIntOrNull() ?: 0)
                },
                label = { Text("上下文窗口长度（tokens）") },
                supportingText = { Text("用于本地控制历史对话裁剪预算（0 = 默认约 16 万字符）。留空或 0 表示默认") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = paramOutputText,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(8)
                    paramOutputText = digits
                    AiSettingsRepository.setMaxOutputTokens(digits.toIntOrNull() ?: 0)
                },
                label = { Text("单次最大输出长度（tokens）") },
                supportingText = { Text("作为 max_tokens 发送（部分 OpenAI 新模型自动用 max_completion_tokens）。0 = 不限制。思考模型请预留充足输出额度") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )

            TextButton(
                onClick = {
                    scope.launch {
                        val m = activeProfile.model.trim()
                        if (m.isEmpty()) {
                            Toast.makeText(context, "请先填写当前模型名称", Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        val found = withContext(Dispatchers.IO) {
                            runCatching {
                                ModelCatalogFetcher(OkHttpHttpTransport()).lookupSingleModelMetadata(m, activeProfile.presetId, AgentRunController())
                            }.getOrNull()
                        }
                        if (found != null) {
                            AiSettingsRepository.updateProfile(activeProfile.id) { p ->
                                p.copy(
                                    contextWindow = found.contextWindow.takeIf { it > 0 } ?: p.contextWindow,
                                    maxOutputTokens = found.maxOutputTokens.takeIf { it > 0 } ?: p.maxOutputTokens,
                                    reasoningEfforts = found.reasoningEfforts.ifEmpty { p.reasoningEfforts },
                                    reasoningEffort = p.reasoningEffort.ifBlank { com.yule.morph.agent.data.AiProfileCodec.suggestedEffort(found.reasoningEfforts) }
                                )
                            }
                            Toast.makeText(context, "已补全：上下文 ${compactTokens(found.contextWindow)}，最大输出 ${compactTokens(found.maxOutputTokens)}", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, "公开目录未找到该模型，可手动填写参数", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            ) { Text("从公开目录补全当前模型参数") }
        }

        M3SectionHeader("自定义提示词（AGENTS.md 式注入）")

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(18.dp)
        ) {
            OutlinedTextField(
                value = customPrompt,
                onValueChange = { AiSettingsRepository.setCustomSystemPrompt(it) },
                label = { Text("注入到所有对话最前面的提示词") },
                placeholder = { Text("例如：回答尽量简短；涉及转换质量时优先保证清晰度；文件命名统一用中文…") },
                supportingText = { Text("类似 AGENTS.md，每轮请求都会拼在 Morph Agent 系统提示词的最前面，对所有会话生效") },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
        }

        M3SectionHeader("工具权限管理")

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "可单独设置每个工具的策略：放行直接执行、批准先弹卡确认、拒绝禁止调用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { AiSettingsRepository.resetToolPermissions() }) { Text("重置全部") }
            }
            AiSettingsRepository.knownTools.filter { networkToolsVisible || it.first !in NETWORK_TOOL_NAMES }.forEach { (toolName, label) ->
                val mode = toolPerms[toolName] ?: ToolPermissionMode.ALLOW
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceBright)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (toolName in NETWORK_TOOL_NAMES) {
                            Text(
                                "需联网",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.tertiaryContainer)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Text(label, style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        text = when (toolName) {
                            "ask_user" -> "$toolName · 模型向你提问；拒绝则禁止它弹问题卡"
                            "submit_conversion_jobs" -> "$toolName · 未手动设置时跟随下方「自动执行转换任务」"
                            else -> toolName
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    M3SegmentedControl(
                        options = listOf("默认放行", "需要批准", "默认拒绝"),
                        selectedIndex = when (mode) {
                            ToolPermissionMode.ALLOW -> 0
                            ToolPermissionMode.ASK -> 1
                            ToolPermissionMode.DENY -> 2
                        },
                        onSelect = { idx ->
                            AiSettingsRepository.setToolPermission(
                                toolName,
                                when (idx) {
                                    0 -> ToolPermissionMode.ALLOW
                                    1 -> ToolPermissionMode.ASK
                                    else -> ToolPermissionMode.DENY
                                }
                            )
                        }
                    )
                }
            }
        }

        M3SectionHeader("聊天浏览体验")

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            M3SegmentedSwitchItem(
                index = 0,
                count = 6,
                title = "浏览内容时自动收起栏位",
                summary = if (immersiveEnabled) "已开启：向上滑屏（往下看内容）时顶栏向上、输入框向下收起；向下滑屏或回到底部恢复" else "默认关闭。开启后顶栏与输入框悬浮在对话上方，收起后不留空隙",
                checked = immersiveEnabled,
                onCheckedChange = { AiSettingsRepository.setImmersiveScrollEnabled(it) }
            )
            M3SegmentedSwitchItem(
                index = 1,
                count = 6,
                title = "收起顶栏",
                summary = if (immersiveTopBar) "滚动收起时隐藏顶部栏位" else "滚动收起时保持顶栏显示",
                checked = immersiveTopBar,
                onCheckedChange = { AiSettingsRepository.setImmersiveHideTopBar(it) },
                enabled = immersiveEnabled
            )
            M3SegmentedSwitchItem(
                index = 2,
                count = 6,
                title = "收起输入区域",
                summary = if (immersiveInput) "滚动收起时隐藏底部输入框区域" else "滚动收起时保持输入区域显示",
                checked = immersiveInput,
                onCheckedChange = { AiSettingsRepository.setImmersiveHideInput(it) },
                enabled = immersiveEnabled
            )
            M3SegmentedSwitchItem(
                index = 3,
                count = 6,
                title = "收起底栏",
                summary = if (immersiveBottomBar) "Agent 页收起输入区域时同时隐藏底部导航栏" else "Agent 页收起输入区域时保持底部导航栏显示",
                checked = immersiveBottomBar,
                onCheckedChange = { AiSettingsRepository.setImmersiveHideBottomBar(it) },
                enabled = immersiveEnabled && immersiveInput
            )
            M3SegmentedSwitchItem(
                index = 4,
                count = 6,
                title = "在底栏显示入口",
                summary = if (agentBottomTabEnabled) "已开启：底部导航栏中间（第 3 个标签）显示 Agent 入口" else "已关闭：底栏恢复 4 个标签，仍可通过首页入口卡或下方按钮进入 Morph Agent",
                checked = agentBottomTabEnabled,
                onCheckedChange = { AiSettingsRepository.setAgentBottomTabEnabled(it) }
            )
            M3SegmentedSwitchItem(
                index = 5,
                count = 6,
                title = "展示“回到底部”按钮",
                summary = if (showBackToBottomButton) "开启：有未读新内容时在对话右下角显示回到底部 / 交付文件悬浮按钮" else "已关闭：不再显示右下角悬浮回到底部按钮（上滑阅读更干净）",
                checked = showBackToBottomButton,
                onCheckedChange = { AiSettingsRepository.setShowBackToBottomButton(it) }
            )
        }

        M3SectionHeader("执行与联网控制")

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            M3SegmentedSwitchItem(
                index = 0,
                count = 5,
                title = "自动执行转换任务",
                summary = if (autoExecute) "已开启：预检通过后直接入队（可被上方工具权限覆盖）" else "默认关闭：AI 提交转换前会弹确认卡，由你把关",
                checked = autoExecute,
                onCheckedChange = { AiSettingsRepository.setAutoExecuteJobs(it) }
            )
            M3SegmentedSwitchItem(
                index = 1,
                count = 5,
                title = "禁用联网工具",
                summary = if (networkDisabled) "已开启：与模型正常对话不受影响；联网工具仍展示给模型，但调用会报错并由模型提醒你开启联网" else "默认关闭：联网工具可正常查询。此开关只控制汇率等联网工具，永远不会拦截你与模型的对话",
                checked = networkDisabled,
                onCheckedChange = { AiSettingsRepository.setNetworkDisabled(it) }
            )
            M3SegmentedSwitchItem(
                index = 2,
                count = 5,
                title = "联网工具展示",
                summary = if (networkToolsVisible) "默认开启：换算页展示「汇率」，工具权限列表与模型工具列表展示联网工具（带「需联网」徽标）" else "已关闭：不展示汇率换算与联网工具，模型也不会获得联网工具",
                checked = networkToolsVisible,
                onCheckedChange = { AiSettingsRepository.setNetworkToolsVisible(it) }
            )
            M3SegmentedSwitchItem(
                index = 3,
                count = 5,
                title = "思考与工具过程默认展开",
                summary = if (processDefaultExpanded) "默认展开显示思考与工具调用过程（仍可手动折叠）" else "默认折叠成小卡片，保持界面干净；点击卡片可临时展开查看",
                checked = processDefaultExpanded,
                onCheckedChange = { AiSettingsRepository.setProcessDefaultExpanded(it) }
            )
            M3SegmentedSwitchItem(
                index = 4,
                count = 5,
                title = "思考内容默认展开",
                summary = if (reasoningDefaultExpanded) "展开过程卡后，每段思考默认完整展开（每段仍可单独折叠）" else "默认关闭：每段思考折叠成小标题加一行预览，工具穿插在两段思考之间原位显示；可逐段点开",
                checked = reasoningDefaultExpanded,
                onCheckedChange = { AiSettingsRepository.setReasoningDefaultExpanded(it) }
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
                text = "• 默认只向当前启用的模型接口发送：对话文字、文件名/格式/大小等元数据、工具结果。\n" +
                    "• 不会上传你的图片、视频、PDF 或压缩包原始二进制文件给模型。\n" +
                    "• 「拉取模型」只向该服务商 /models 发送 Bearer Key；公开目录补全参数时不携带 API Key。\n" +
                    "• 模型接口地址与 Key 完全由你掌控，Morph 没有任何自建中转服务器。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onOpenAgent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("进入 Morph Agent")
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    AppOptionSheet(request = pickerRequest, onDismiss = { pickerRequest = null })

    if (deleteConfirmOpen) {
        AlertDialog(
            onDismissRequest = { deleteConfirmOpen = false },
            title = { Text("删除服务商档案") },
            text = { Text("确定删除「${editProfile.name}」及其独立保存的 API Key 吗？本地历史对话不会删除。") },
            confirmButton = {
                TextButton(onClick = {
                    deleteConfirmOpen = false
                    AiSettingsRepository.deleteProfile(editProfile.id)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteConfirmOpen = false }) { Text("取消") } }
        )
    }

    if (fetchOpen) {
        ModalBottomSheet(onDismissRequest = { fetchOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            ) {
                val targetProfile = profiles.firstOrNull { it.id == fetchTargetId }
                Text("拉取模型${targetProfile?.let { " · ${it.name}" } ?: ""}", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))

                if (fetchLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 18.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在请求 /models 端点…", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    if (fetchError != null) {
                        Text(
                            text = "拉取提示：${fetchError}\n获取不到不代表模型不能用！你可在下方手动输入模型 ID 加入，并使用公开目录补全参数。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    } else {
                        Text(
                            text = "共获取 ${fetchedModels.size} 个模型，已勾选 ${fetchSelected.size} 个作为候选${if (fetchMetaLoading) "（正在从公开目录补全缺失的上下文/思考参数…）" else "（参数已就绪）"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }

                    OutlinedTextField(
                        value = fetchSearch,
                        onValueChange = { fetchSearch = it },
                        placeholder = { Text("搜索模型 ID 或名称…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { fetchSelected = fetchedModels.map { it.id }.toSet() }) { Text("全选") }
                        TextButton(onClick = { fetchSelected = emptySet() }) { Text("清空选择") }
                        Spacer(Modifier.weight(1f))
                        if (fetchTargetId.isNotBlank() && !fetchLoading && fetchError != null) {
                            TextButton(onClick = { targetProfile?.let { launchModelFetch(it) } }) { Text("重试 /models") }
                        }
                    }

                    val filtered = fetchedModels.filter {
                        fetchSearch.isBlank() || it.id.contains(fetchSearch, ignoreCase = true) || it.displayName.contains(fetchSearch, ignoreCase = true)
                    }
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(filtered, key = { it.id }) { m ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        fetchSelected = if (m.id in fetchSelected) fetchSelected - m.id else fetchSelected + m.id
                                    }
                                    .padding(vertical = 4.dp)
                            ) {
                                Checkbox(checked = m.id in fetchSelected, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.id, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = buildString {
                                            if (m.displayName.isNotBlank()) append(m.displayName).append(" · ")
                                            append("上下文 ").append(compactTokens(m.contextWindow))
                                            append(" · 输出 ").append(compactTokens(m.maxOutputTokens))
                                            if (m.reasoningEfforts.isNotEmpty()) append(" · 思考 ").append(m.reasoningEfforts.joinToString("/"))
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sheetManualText,
                            onValueChange = { sheetManualText = it },
                            label = { Text("手动输入模型 ID") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            val id = sheetManualText.trim()
                            if (id.isNotEmpty()) {
                                scope.launch {
                                    var item = fetchedModels.firstOrNull { it.id == id } ?: FetchedModel(id = id)
                                    if (item.contextWindow == 0) {
                                        val enriched = withContext(Dispatchers.IO) {
                                            runCatching {
                                                ModelCatalogFetcher(OkHttpHttpTransport()).lookupSingleModelMetadata(id, targetProfile?.presetId.orEmpty(), AgentRunController())
                                            }.getOrNull()
                                        }
                                        if (enriched != null) item = ModelCatalogParser.enrich(item, enriched)
                                    }
                                    fetchedModels = (fetchedModels.filterNot { it.id == id } + item).sortedBy { it.id }
                                    fetchSelected = fetchSelected + id
                                    sheetManualText = ""
                                }
                            }
                        }) { Text("添加") }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { fetchOpen = false }) { Text("取消") }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            val selected = fetchedModels.filter { it.id in fetchSelected }
                            AiSettingsRepository.applyFetchedModels(fetchTargetId, selected)
                            fetchOpen = false
                            Toast.makeText(context, "已保存 ${selected.size} 个候选模型", Toast.LENGTH_SHORT).show()
                        }) {
                            Text("保存所选候选（${fetchSelected.size}）")
                        }
                    }
                }
            }
        }
    }
}

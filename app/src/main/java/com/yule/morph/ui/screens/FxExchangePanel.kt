package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yule.morph.agent.net.FxCalculator
import com.yule.morph.agent.net.FxCurrency
import com.yule.morph.agent.net.FxFormat
import com.yule.morph.agent.net.FxProvider
import com.yule.morph.agent.net.FxQueryPlanner
import com.yule.morph.agent.net.FxRatesRequest
import com.yule.morph.agent.net.FxRow
import com.yule.morph.agent.net.FrankfurterParser
import com.yule.morph.agent.net.OkHttpFrankfurterGateway
import com.yule.morph.ui.components.M3SegmentedControl
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val POPULAR_FX = listOf("USD", "CNY", "EUR", "GBP", "HKD", "JPY", "KRW", "AUD", "CAD", "SGD", "CHF", "NZD", "INR", "BTC", "ETH", "XAU")

private fun fmtFxDec(raw: BigDecimal?): String =
    raw?.setScale(6, RoundingMode.HALF_UP)?.stripTrailingZeros()?.toPlainString() ?: "—"

@Composable
fun FxExchangePanel() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val gateway = remember { OkHttpFrankfurterGateway.shared }

    var modeIdx by remember { mutableIntStateOf(0) } // 0 latest, 1 historical, 2 series, 3 catalog
    var amountText by remember { mutableStateOf("100") }
    var baseCode by remember { mutableStateOf("CNY") }
    var quotes by remember { mutableStateOf(listOf("USD", "EUR")) }
    var customQuote by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf(LocalDate.now().minusDays(7).toString()) }
    var fromText by remember { mutableStateOf(LocalDate.now().minusDays(30).toString()) }
    var toText by remember { mutableStateOf(LocalDate.now().toString()) }
    var group by remember { mutableStateOf("") }

    var providersText by remember { mutableStateOf("") }
    var providerRouteText by remember { mutableStateOf("") }
    var expandProviders by remember { mutableStateOf(false) }
    var formatIdx by remember { mutableIntStateOf(0) } // 0 JSON, 1 CSV, 2 NDJSON
    var advancedOpen by remember { mutableStateOf(false) }

    var loading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<FxRow>>(emptyList()) }
    var queriedMode by remember { mutableIntStateOf(0) }
    var lastUrl by remember { mutableStateOf("") }
    var chartQuote by remember { mutableStateOf("USD") }

    // Catalog browser states
    var catalogTab by remember { mutableIntStateOf(0) } // 0 currencies, 1 providers
    var currencies by remember { mutableStateOf<List<FxCurrency>>(emptyList()) }
    var providersList by remember { mutableStateOf<List<FxProvider>>(emptyList()) }
    var catalogLoading by remember { mutableStateOf(false) }
    var catalogError by remember { mutableStateOf<String?>(null) }
    var searchText by remember { mutableStateOf("") }
    var scopeAll by remember { mutableStateOf(false) }
    var selectedProviderKey by remember { mutableStateOf<String?>(null) }

    fun copyText(value: String, label: String) {
        if (value.isNotBlank()) {
            clipboard.setText(AnnotatedString(value))
            Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
        }
    }

    fun currentRequest(forMode: Int): FxRatesRequest = FxRatesRequest(
        base = baseCode.trim().uppercase().ifBlank { "CNY" },
        quotes = quotes.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct().ifEmpty { listOf("USD") },
        date = if (forMode == 1) dateText.trim() else "",
        from = if (forMode == 2) fromText.trim() else "",
        to = if (forMode == 2) toText.trim() else "",
        group = if (forMode == 2) group else "",
        providers = providersText.trim(),
        expandProviders = expandProviders,
        providerRoute = providerRouteText.trim()
    )

    fun runQuery(forMode: Int = modeIdx) {
        if (loading) return
        scope.launch {
            loading = true
            errorText = null
            try {
                FxQueryPlanner.validateDate(dateText)
                FxQueryPlanner.validateDate(fromText)
                FxQueryPlanner.validateDate(toText)
                if (forMode == 1 && dateText.trim().isEmpty()) {
                    throw IllegalArgumentException("请输入历史日期（YYYY-MM-DD）")
                }
                val req = currentRequest(forMode)
                val fmt = when (formatIdx) { 1 -> FxFormat.CSV; 2 -> FxFormat.NDJSON; else -> FxFormat.JSON }
                val url = FxQueryPlanner.ratesUrl(req, fmt)
                lastUrl = url
                val body = gateway.getBody(url, fmt)
                val parsed = withContext(Dispatchers.Default) { FrankfurterParser.parseRates(body, fmt) }
                rows = parsed
                queriedMode = forMode
                if (parsed.isEmpty()) {
                    errorText = "没有查到匹配数据（周末/节假日休市或该币种无报价），可换工作日或币种重试"
                } else if (parsed.firstOrNull { it.quote == chartQuote } == null) {
                    chartQuote = parsed.first().quote
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                rows = emptyList()
                errorText = e.message ?: "查询失败，请检查网络后重试"
            } finally {
                loading = false
            }
        }
    }

    fun loadCatalog(force: Boolean = false) {
        if (catalogLoading) return
        if (!force) {
            if (catalogTab == 0 && currencies.isNotEmpty()) return
            if (catalogTab == 1 && providersList.isNotEmpty()) return
        }
        scope.launch {
            catalogLoading = true
            catalogError = null
            try {
                if (catalogTab == 0) {
                    val body = gateway.getBody(FxQueryPlanner.currenciesUrl(scopeAll))
                    currencies = withContext(Dispatchers.Default) { FrankfurterParser.parseCurrenciesJson(body) }
                } else {
                    val body = gateway.getBody(FxQueryPlanner.providersUrl())
                    providersList = withContext(Dispatchers.Default) { FrankfurterParser.parseProvidersJson(body) }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                catalogError = e.message ?: "目录加载失败，请检查网络"
            } finally {
                catalogLoading = false
            }
        }
    }

    LaunchedEffect(Unit) { runQuery(0) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        M3SegmentedControl(
            options = listOf("最新汇率", "历史汇率", "时间序列"),
            selectedIndex = modeIdx.coerceIn(0, 2),
            onSelect = { idx ->
                modeIdx = idx
                runQuery(idx)
            }
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            FilterChip(
                selected = modeIdx == 3,
                onClick = {
                    modeIdx = 3
                    loadCatalog()
                },
                label = { Text("币种与数据源目录", style = MaterialTheme.typography.labelSmall) }
            )
        }

        if (modeIdx != 3) {
            // Input card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceBright)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (modeIdx == 0 || modeIdx == 1) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.filter { c -> c.isDigit() || c in ".-+eE" } },
                        label = { Text("换算金额（留空只看汇率）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = baseCode,
                    onValueChange = { baseCode = it.uppercase().take(10) },
                    label = { Text("基准币种（Base）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("CNY", "USD", "EUR", "HKD", "JPY", "GBP").forEach { c ->
                        FilterChip(selected = baseCode == c, onClick = { baseCode = c }, label = { Text(c) })
                    }
                }

                Text("目标币种（可多选）：${quotes.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    POPULAR_FX.forEach { c ->
                        FilterChip(
                            selected = c in quotes,
                            onClick = {
                                quotes = if (c in quotes) quotes.filterNot { it == c } else quotes + c
                            },
                            label = { Text(c) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customQuote,
                        onValueChange = { customQuote = it.uppercase().take(10) },
                        label = { Text("添加自定义目标代码（如 BTC、XAU）") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        val c = customQuote.trim()
                        if (c.isNotEmpty() && c !in quotes) quotes = quotes + c
                        customQuote = ""
                    }) { Text("添加") }
                }

                if (modeIdx == 1) {
                    OutlinedTextField(
                        value = dateText,
                        onValueChange = { dateText = it },
                        label = { Text("历史日期（YYYY-MM-DD，支持 1948 年起）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("昨天" to 1L, "7天前" to 7L, "30天前" to 30L, "一年前" to 365L).forEach { (label, days) ->
                            FilterChip(
                                selected = dateText == LocalDate.now().minusDays(days).toString(),
                                onClick = { dateText = LocalDate.now().minusDays(days).toString() },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                if (modeIdx == 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = fromText,
                            onValueChange = { fromText = it },
                            label = { Text("开始日期 from") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = toText,
                            onValueChange = { toText = it },
                            label = { Text("结束日期 to") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("近7天" to 7L, "近30天" to 30L, "近90天" to 90L, "近1年" to 365L).forEach { (label, days) ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    fromText = LocalDate.now().minusDays(days).toString()
                                    toText = LocalDate.now().toString()
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("" to "按日", "week" to "按周", "month" to "按月").forEach { (g, label) ->
                            FilterChip(selected = group == g, onClick = { group = g }, label = { Text(label) })
                        }
                    }
                }

                TextButton(onClick = { advancedOpen = !advancedOpen }) {
                    Text(if (advancedOpen) "收起高级参数" else "展开高级参数（数据源 / expand / 格式）")
                }
                if (advancedOpen) {
                    HorizontalDivider()
                    OutlinedTextField(
                        value = providersText,
                        onValueChange = { providersText = it },
                        label = { Text("providers 过滤（如 ECB 或多个逗号分隔，留空默认混合）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = providerRouteText,
                        onValueChange = { providerRouteText = it },
                        label = { Text("来源专用路由 provider（可选，如 ECB 或 NBP.B）") },
                        singleLine = true,
                        supportingText = { Text("填写后请求 /v2/providers/{provider}/rates 直查该机构数据") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("附带各来源明细（expand=providers）", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = expandProviders, onCheckedChange = { expandProviders = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("响应格式", style = MaterialTheme.typography.bodySmall)
                        listOf("JSON", "CSV", "NDJSON").forEachIndexed { idx, label ->
                            FilterChip(selected = formatIdx == idx, onClick = { formatIdx = idx }, label = { Text(label) })
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { runQuery(modeIdx) }, enabled = !loading) {
                        if (loading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (loading) "正在查询…" else "查询汇率")
                    }
                    TextButton(onClick = {
                        val fmt = when (formatIdx) { 1 -> FxFormat.CSV; 2 -> FxFormat.NDJSON; else -> FxFormat.JSON }
                        val url = lastUrl.ifBlank { FxQueryPlanner.ratesUrl(currentRequest(modeIdx), fmt) }
                        copyText(url, "API 请求地址")
                    }) { Text("复制 API URL") }
                    if (rows.isNotEmpty()) {
                        TextButton(onClick = {
                            val csv = buildString {
                                appendLine("date,base,quote,rate")
                                rows.forEach { appendLine("${it.date},${it.base},${it.quote},${it.rate}") }
                            }
                            copyText(csv, "CSV 结果")
                        }) { Text("复制 CSV") }
                    }
                }
            }

            errorText?.let { err ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(16.dp)
                ) {
                    Text(err, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (rows.isNotEmpty() && !loading) {
                if (queriedMode == 2) {
                    val resultQuotes = rows.map { it.quote }.distinct()
                    if (resultQuotes.size > 1) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            resultQuotes.forEach { q ->
                                FilterChip(selected = chartQuote == q, onClick = { chartQuote = q }, label = { Text(q) })
                            }
                        }
                    }
                    val targetQ = if (chartQuote in resultQuotes) chartQuote else resultQuotes.first()
                    val qRows = rows.filter { it.quote == targetQ }.sortedBy { it.date }
                    val stats = FxCalculator.summarize(rows).firstOrNull { it.quote == targetQ }
                    val parsedAmount = amountText.trim().toBigDecimalOrNull()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surfaceBright)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("时间序列 · 1 ${qRows.first().base} → $targetQ", style = MaterialTheme.typography.titleSmall)
                        val vals = qRows.mapNotNull { it.rate.toDoubleOrNull() }
                        if (vals.size >= 2) {
                            val minV = vals.min()
                            val maxV = vals.max()
                            val span = (maxV - minV).takeIf { it > 0 } ?: 1.0
                            val lineColor = MaterialTheme.colorScheme.primary
                            val gridColor = MaterialTheme.colorScheme.outlineVariant
                            Canvas(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                                val w = size.width
                                val h = size.height
                                for (i in 0..3) {
                                    val y = h * i / 3f
                                    drawLine(gridColor, start = Offset(0f, y), end = Offset(w, y), strokeWidth = 1.5f)
                                }
                                for (i in 0 until vals.size - 1) {
                                    val x1 = w * i / (vals.size - 1)
                                    val x2 = w * (i + 1) / (vals.size - 1)
                                    val y1 = (h - ((vals[i] - minV) / span * (h * 0.84) + h * 0.08)).toFloat()
                                    val y2 = (h - ((vals[i + 1] - minV) / span * (h * 0.84) + h * 0.08)).toFloat()
                                    drawLine(lineColor, start = Offset(x1.toFloat(), y1), end = Offset(x2.toFloat(), y2), strokeWidth = 5f)
                                }
                            }
                        }
                        if (stats != null) {
                            Text(
                                "首值 ${stats.firstRate}（${stats.firstDate}） · 末值 ${stats.lastRate}（${stats.lastDate}）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "区间最低 ${stats.minRate} · 最高 ${stats.maxRate} · 区间涨跌 ${stats.changePercent?.let { "$it%" } ?: "—"}（共 ${stats.count} 条）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        HorizontalDivider()
                        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                            qRows.asReversed().forEach { r ->
                                val amtText = parsedAmount?.let { am -> r.rate.toBigDecimalOrNull()?.let { rt -> FxCalculator.multiply(am, rt) } }
                                Text(
                                    text = buildString {
                                        append(r.date).append("  ·  ").append(r.rate)
                                        if (amtText != null) append("   ($amtText $targetQ)")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }
                        }
                    }
                } else {
                    val amount = amountText.trim().toBigDecimalOrNull()
                    rows.take(20).forEach { r ->
                        val rt = r.rate.toBigDecimalOrNull()
                        val outVal = if (amount != null && rt != null) FxCalculator.multiply(amount, rt) else null
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (outVal != null) "$amountText ${r.base} ≈ $outVal ${r.quote}" else "1 ${r.base} = ${r.rate} ${r.quote}",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "参考日期 ${r.date} · 1 ${r.base} = ${r.rate} ${r.quote}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                                TextButton(onClick = { copyText(outVal ?: r.rate, "结果") }) { Text("复制") }
                            }
                            if (expandProviders && r.providers.isNotEmpty()) {
                                val sample = r.providers.take(8).joinToString("  ") { "${it.key}:${it.rate}" }
                                Text(
                                    text = "来源明细（${r.providers.size}）：$sample${if (r.providers.size > 8) " …" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = "汇率为官方/央行参考中间价（非实时盘口价，每日更新一次或数次）。Exchange rates: Frankfurter (frankfurter.dev)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            // Catalog browser: currencies & providers
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceBright)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                M3SegmentedControl(
                    options = listOf("币种（含贵金属/加密）", "央行与数据源"),
                    selectedIndex = catalogTab,
                    onSelect = { catalogTab = it; loadCatalog() }
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        label = { Text(if (catalogTab == 0) "搜索代码或名称" else "搜索名称或 key") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { loadCatalog(force = true) }) { Text("刷新") }
                }
                if (catalogTab == 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("含历史/退市货币等全部（scope=all）", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = scopeAll, onCheckedChange = { scopeAll = it; loadCatalog(force = true) })
                    }
                }

                if (catalogLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("正在拉取目录…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                catalogError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                if (catalogTab == 0) {
                    val filtered = currencies.filter {
                        searchText.isBlank() || it.code.lowercase().contains(searchText.lowercase()) || it.name.lowercase().contains(searchText.lowercase())
                    }
                    Text("共 ${filtered.size} 项 · 点「用作基准」即可换算", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                        filtered.forEach { c ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${c.code} · ${c.name} ${if (c.symbol.isNotBlank()) "(${c.symbol})" else ""}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${c.type} · 数据范围 ${c.startDate.ifBlank { "?" }} ~ ${c.endDate.ifBlank { "至今" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(onClick = {
                                    baseCode = c.code
                                    modeIdx = 0
                                    runQuery(0)
                                }) { Text("用作基准") }
                            }
                            HorizontalDivider()
                        }
                    }
                } else {
                    val filtered = providersList.filter {
                        searchText.isBlank() || it.name.lowercase().contains(searchText.lowercase()) || it.key.lowercase().contains(searchText.lowercase())
                    }
                    Text("共 ${filtered.size} 个来源（共 133 家官方/央行来源）· 点行展开详情", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                        filtered.forEach { p ->
                            val expanded = selectedProviderKey == p.key
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (expanded) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceBright)
                                    .padding(6.dp)
                            ) {
                                TextButton(onClick = { selectedProviderKey = if (expanded) null else p.key }) {
                                    Column(horizontalAlignment = Alignment.Start) {
                                        Text("${p.name}（${p.key}）", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                        Text(
                                            "基准 ${p.pivotCurrency} · ${p.frequency} · 国家/地区 ${p.countryCode} · ${p.currencies.size} 币种",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (expanded) {
                                    Text(
                                        "数据集 key：${p.datasetKeys.take(12).joinToString(", ")}${if (p.datasetKeys.size > 12) " …" else ""}\n覆盖币种：${p.currencies.take(40).joinToString(", ")}${if (p.currencies.size > 40) " …" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )
                                    TextButton(onClick = {
                                        providerRouteText = p.key
                                        providersText = ""
                                        modeIdx = 0
                                        runQuery(0)
                                    }) { Text("用该来源直查最新汇率 →") }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

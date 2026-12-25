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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yule.morph.agent.net.GeoSearchHit
import com.yule.morph.agent.net.OkHttpNominatimGateway
import com.yule.morph.agent.net.ReverseGeoResult
import com.yule.morph.conversion.GeoCoordSystem
import com.yule.morph.conversion.GeoCoordTransform
import com.yule.morph.ui.components.M3SegmentedControl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun GeoCoordPanel() {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var lngText by rememberSaveable { mutableStateOf("116.391") }
    var latText by rememberSaveable { mutableStateOf("39.907") }
    var fromSystem by remember { mutableStateOf(GeoCoordSystem.WGS84) }

    val lng = lngText.trim().toDoubleOrNull()
    val lat = latText.trim().toDoubleOrNull()
    val valid = lng != null && lat != null && lng in -180.0..180.0 && lat in -90.0..90.0
    val results = if (valid) GeoCoordTransform.convertAll(lng!!, lat!!, fromSystem) else null

    fun copy(text: String) {
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, "已复制坐标", Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("源坐标系：${fromSystem.label}（点下方任一行可把它设为源）", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GeoCoordSystem.values().forEach { sys ->
                    FilterChip(
                        selected = fromSystem == sys,
                        onClick = { fromSystem = sys },
                        label = { Text(sys.label) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = lngText,
                    onValueChange = { lngText = it.filter { c -> c.isDigit() || c in ".-" } },
                    label = { Text("经度 Lng（-180~180）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = latText,
                    onValueChange = { latText = it.filter { c -> c.isDigit() || c in ".-" } },
                    label = { Text("纬度 Lat（-90~90）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            if (lngText.isNotBlank() && latText.isNotBlank() && !valid) {
                Text("请输入有效经纬度数值（经度 -180~180，纬度 -90~90）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (valid && GeoCoordTransform.isOutOfChina(lng!!, lat!!) && (fromSystem == GeoCoordSystem.WGS84 || fromSystem == GeoCoordSystem.GCJ02 || fromSystem == GeoCoordSystem.CGCS2000)) {
                Text(
                    "该位置在中国大陆范围外：WGS84 / GCJ-02 按标准算法保持无偏移，BD-09 仍按公式换算。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GeoCoordSystem.values().forEach { sys ->
                val coord = results?.get(sys)
                val text = coord?.let { String.format(java.util.Locale.US, "%.7f, %.7f", it.lng, it.lat) } ?: "—"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (sys == fromSystem) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceBright
                        )
                        .clickable { fromSystem = sys }
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                sys.label + if (sys == fromSystem) "（当前源）" else "",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = com.yule.morph.ui.theme.LocalMonoFontFamily.current,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                            Text(sys.hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { if (coord != null) copy(text) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "复制该坐标系经纬度")
                        }
                    }
                }
            }
        }
        Text(
            text = "纯本地离线计算，不发送坐标。说明：CGCS2000 与 WGS84 参考椭球差异在厘米级以内，日常纠偏按坐标值一致处理；WGS84 与 GCJ-02 在中国境外无加密偏移。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun GeoAddressPanel() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val gateway = remember { OkHttpNominatimGateway() }

    var modeIdx by remember { mutableIntStateOf(0) } // 0 address -> coords, 1 coords -> address
    var addressText by rememberSaveable { mutableStateOf("") }
    var latText by rememberSaveable { mutableStateOf("39.9074") }
    var lonText by rememberSaveable { mutableStateOf("116.3913") }
    var zoom by remember { mutableIntStateOf(18) }

    var loading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var searchResults by remember { mutableStateOf<List<GeoSearchHit>>(emptyList()) }
    var reverseResult by remember { mutableStateOf<ReverseGeoResult?>(null) }
    var lastSearchedText by remember { mutableStateOf("") }

    fun copy(text: String, label: String) {
        if (text.isNotBlank()) {
            clipboard.setText(AnnotatedString(text))
            Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
        }
    }

    fun runSearch() {
        if (loading) return
        val q = addressText.trim()
        if (q.isEmpty()) {
            errorText = "请先输入要查询的地址"
            return
        }
        scope.launch {
            loading = true
            errorText = null
            try {
                val res = gateway.searchAddress(q, limit = 5)
                searchResults = res
                lastSearchedText = q
                if (res.isEmpty()) errorText = "没有找到匹配的地址，试试加上城市名或更具体的街道门牌"
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                errorText = e.message ?: "地址查询失败，请检查网络后重试"
            } finally {
                loading = false
            }
        }
    }

    fun runReverse() {
        if (loading) return
        val lat = latText.trim().toDoubleOrNull()
        val lon = lonText.trim().toDoubleOrNull()
        if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
            errorText = "请输入有效纬度（-90~90）与经度（-180~180）"
            return
        }
        scope.launch {
            loading = true
            errorText = null
            try {
                reverseResult = gateway.reverseGeocode(lat, lon, zoom)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                errorText = e.message ?: "逆地理查询失败，请检查网络后重试"
            } finally {
                loading = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(14.dp)
        ) {
            Text(
                "在线查询 OpenStreetMap Nominatim：已内置全局严格限流（每秒最多 1 次请求，间隔 ≥1.05 秒）与 6 小时本地缓存，相同查询不重复消耗请求。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        M3SegmentedControl(
            options = listOf("地址转经纬度", "经纬度转地址"),
            selectedIndex = modeIdx,
            onSelect = {
                modeIdx = it
                errorText = null
            }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (modeIdx == 0) {
                OutlinedTextField(
                    value = addressText,
                    onValueChange = { addressText = it },
                    label = { Text("输入详细地址（建议带城市，如：北京市东城区天安门）") },
                    placeholder = { Text("输入中文或英文地址…") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { runSearch() }, enabled = !loading) {
                        if (loading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (loading) "查询中（排队限流）…" else "查询经纬度")
                    }
                    if (lastSearchedText.isNotBlank()) {
                        TextButtonSmall(onClick = { addressText = lastSearchedText; runSearch() }) { Text("重查上次") }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it.filter { c -> c.isDigit() || c in ".-" } },
                        label = { Text("纬度 Lat") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { lonText = it.filter { c -> c.isDigit() || c in ".-" } },
                        label = { Text("经度 Lng") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("解析精度级别（zoom）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(18 to "门牌级 18", 16 to "街道级 16", 14 to "街区级 14", 10 to "区县级 10", 8 to "城市级 8").forEach { (z, label) ->
                        FilterChip(selected = zoom == z, onClick = { zoom = z }, label = { Text(label) })
                    }
                }
                Button(onClick = { runReverse() }, enabled = !loading) {
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (loading) "反查中（排队限流）…" else "反查地址")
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

        if (modeIdx == 0) {
            searchResults.forEach { hit ->
                val coordStr = String.format(java.util.Locale.US, "%.6f, %.6f", hit.lon, hit.lat)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(hit.name.ifBlank { hit.displayName.substringBefore(',') }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(hit.displayName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f))
                    Text(
                        "经度 ${"%.6f".format(java.util.Locale.US, hit.lon)}  ·  纬度 ${"%.6f".format(java.util.Locale.US, hit.lat)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButtonSmall(onClick = { copy(coordStr, "经纬度") }) { Text("复制坐标") }
                        TextButtonSmall(onClick = { copy("${"%.6f".format(java.util.Locale.US, hit.lon)}, ${"%.6f".format(java.util.Locale.US, hit.lat)}", "经度") }) { Text("只复制经度") }
                        TextButtonSmall(onClick = { copy(hit.displayName, "地址") }) { Text("复制地址") }
                    }
                }
            }
        } else {
            reverseResult?.let { r ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("反查到的地址", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    Text(r.displayName, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    if (r.address.isNotEmpty()) {
                        HorizontalDivider()
                        val labels = listOf(
                            "country" to "国家", "state" to "省/州", "city" to "城市", "town" to "城镇",
                            "county" to "区县", "district" to "区", "suburb" to "街道", "quarter" to "社区",
                            "neighbourhood" to "邻里", "road" to "道路", "street" to "街路", "house_number" to "门牌号",
                            "postcode" to "邮编", "village" to "村"
                        )
                        labels.mapNotNull { (k, label) -> r.address[k]?.let { "$label：$it" } }
                            .takeIf { it.isNotEmpty() }
                            ?.let { items ->
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    items.chunked(2).forEach { pair ->
                                        Text(pair.joinToString("    "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                }
                            }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButtonSmall(onClick = { copy(r.displayName, "地址") }) { Text("复制完整地址") }
                        TextButtonSmall(onClick = {
                            val coord = "${"%.6f".format(java.util.Locale.US, r.lon)}, ${"%.6f".format(java.util.Locale.US, r.lat)}"
                            copy(coord, "坐标")
                        }) { Text("复制坐标") }
                    }
                }
            }
        }

        Text(
            text = "坐标为 OSM 标准 WGS84 经纬度（与高德的火星坐标存在偏移，可在「经纬度坐标系」里互转）。\n数据 © OpenStreetMap contributors（ODbL 1.0），仅在你点击查询时发送输入的地址或坐标。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun TextButtonSmall(onClick: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
        content()
    }
}

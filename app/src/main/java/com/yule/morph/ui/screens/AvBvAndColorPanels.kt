package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yule.morph.conversion.BilibiliAvBv
import com.yule.morph.conversion.ColorCodeConverter
import com.yule.morph.conversion.RgbColor
import com.yule.morph.ui.theme.LocalMonoFontFamily
import kotlin.random.Random

@Composable
fun AvBvPanel() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var inputText by rememberSaveable { mutableStateOf("av170001") }

    val parsed = remember(inputText) {
        val t = inputText.trim()
        if (t.isEmpty()) null to null
        else runCatching { BilibiliAvBv.convertAny(t) }.fold({ it to null }, { e -> null to (e.message ?: "格式不正确") })
    }
    val result = parsed.first
    val errorMsg = parsed.second

    fun copy(value: String, label: String) {
        clipboard.setText(AnnotatedString(value))
        Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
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
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                label = { Text("输入 AV 号、BV 号或 B站链接") },
                placeholder = { Text("如 av170001 / BV17x411w7KC") },
                minLines = 1,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            Text("试试示例：", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("av170001", "av2200", "BV1Czc4zeEQq", "av116051358519475").forEach { ex ->
                    FilterChip(selected = inputText.trim() == ex, onClick = { inputText = ex }, label = { Text(ex) })
                }
            }
        }

        if (errorMsg != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(16.dp)
            ) {
                Text(errorMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }

        if (result != null) {
            listOf(
                Triple("AV 号", result.avText, "纯数字：" + result.avNumber.toString()),
                Triple("BV 号", result.bvCode, "标准 12 位视频标识")
            ).forEach { (label, value, sub) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                            Text(
                                value,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, fontFamily = LocalMonoFontFamily.current),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
                        }
                        IconButton(onClick = { copy(value, label) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "复制$label", tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
        }

        Text(
            text = "采用新版 BV 混淆算法（Base58 + 位置映射 + 51 位标志与 XOR，兼容旧编号），本地离线计算，不联网请求 B站。也可直接粘贴分享链接自动提取编号。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun ColorConvertPanel() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var color by remember { mutableStateOf(RgbColor(255, 136, 0)) }
    var hexT by remember { mutableStateOf(ColorCodeConverter.toHex(color)) }
    var rgbT by remember { mutableStateOf(ColorCodeConverter.formatRgb(color)) }
    var hslT by remember { mutableStateOf(ColorCodeConverter.formatHsl(ColorCodeConverter.rgbToHsl(color))) }
    var hsvT by remember { mutableStateOf(ColorCodeConverter.formatHsv(ColorCodeConverter.rgbToHsv(color))) }
    var cmykT by remember { mutableStateOf(ColorCodeConverter.formatCmyk(ColorCodeConverter.rgbToCmyk(color))) }

    fun applyColor(next: RgbColor, sourceField: String) {
        color = next
        if (sourceField != "hex") hexT = ColorCodeConverter.toHex(next)
        if (sourceField != "rgb") rgbT = ColorCodeConverter.formatRgb(next)
        if (sourceField != "hsl") hslT = ColorCodeConverter.formatHsl(ColorCodeConverter.rgbToHsl(next))
        if (sourceField != "hsv") hsvT = ColorCodeConverter.formatHsv(ColorCodeConverter.rgbToHsv(next))
        if (sourceField != "cmyk") cmykT = ColorCodeConverter.formatCmyk(ColorCodeConverter.rgbToCmyk(next))
    }

    fun copy(value: String, label: String) {
        clipboard.setText(AnnotatedString(value))
        Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
    }

    val composeColor = Color(red = color.r / 255f, green = color.g / 255f, blue = color.b / 255f)
    val isLight = (0.299 * color.r + 0.587 * color.g + 0.114 * color.b) > 150.0
    val onSwatchColor = if (isLight) Color.Black else Color.White
    val currentHex = ColorCodeConverter.toHex(color)

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Live preview swatch
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(composeColor)
                .padding(20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Column {
                Text("当前颜色预览", style = MaterialTheme.typography.labelLarge, color = onSwatchColor.copy(alpha = 0.8f))
                Text(
                    currentHex,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, fontFamily = LocalMonoFontFamily.current),
                    color = onSwatchColor
                )
            }
        }

        // Five editable format fields
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FormatFieldRow(
                label = "HEX",
                hint = "格式：#RRGGBB 或 #RGB（如 #FF8800）",
                value = hexT,
                onChange = { hexT = it; ColorCodeConverter.parseHex(it)?.let { c -> applyColor(c, "hex") } },
                isError = hexT.isNotBlank() && ColorCodeConverter.parseHex(hexT) == null,
                onCopy = { copy(currentHex, "HEX") }
            )
            FormatFieldRow(
                label = "RGB",
                hint = "格式：R, G, B（0–255，可带 rgb() 前缀）",
                value = rgbT,
                onChange = { rgbT = it; ColorCodeConverter.parseRgb(it)?.let { c -> applyColor(c, "rgb") } },
                isError = rgbT.isNotBlank() && ColorCodeConverter.parseRgb(rgbT) == null,
                onCopy = { copy(ColorCodeConverter.formatRgb(color), "RGB") }
            )
            FormatFieldRow(
                label = "HSL",
                hint = "格式：H（0–360）, S%（0–100）, L%（0–100）",
                value = hslT,
                onChange = { raw ->
                    hslT = raw
                    ColorCodeConverter.parseNumbers(raw, 3)?.let { n ->
                        if (n[1] in 0.0..100.0 && n[2] in 0.0..100.0) {
                            applyColor(ColorCodeConverter.hslToRgb(n[0], n[1], n[2]), "hsl")
                        }
                    }
                },
                isError = hslT.isNotBlank() && run {
                    val n = ColorCodeConverter.parseNumbers(hslT, 3)
                    n == null || n[1] !in 0.0..100.0 || n[2] !in 0.0..100.0
                },
                onCopy = { copy(ColorCodeConverter.formatHsl(ColorCodeConverter.rgbToHsl(color)), "HSL") }
            )
            FormatFieldRow(
                label = "HSV",
                hint = "格式：H（0–360）, S%（0–100）, V%（0–100）",
                value = hsvT,
                onChange = { raw ->
                    hsvT = raw
                    ColorCodeConverter.parseNumbers(raw, 3)?.let { n ->
                        if (n[1] in 0.0..100.0 && n[2] in 0.0..100.0) {
                            applyColor(ColorCodeConverter.hsvToRgb(n[0], n[1], n[2]), "hsv")
                        }
                    }
                },
                isError = hsvT.isNotBlank() && run {
                    val n = ColorCodeConverter.parseNumbers(hsvT, 3)
                    n == null || n[1] !in 0.0..100.0 || n[2] !in 0.0..100.0
                },
                onCopy = { copy(ColorCodeConverter.formatHsv(ColorCodeConverter.rgbToHsv(color)), "HSV") }
            )
            FormatFieldRow(
                label = "CMYK",
                hint = "格式：C%, M%, Y%, K%（各项 0–100）",
                value = cmykT,
                onChange = { raw ->
                    cmykT = raw
                    ColorCodeConverter.parseNumbers(raw, 4)?.let { n ->
                        if (n.all { it in 0.0..100.0 }) {
                            applyColor(ColorCodeConverter.cmykToRgb(n[0], n[1], n[2], n[3]), "cmyk")
                        }
                    }
                },
                isError = cmykT.isNotBlank() && run {
                    val n = ColorCodeConverter.parseNumbers(cmykT, 4)
                    n == null || n.any { it !in 0.0..100.0 }
                },
                onCopy = { copy(ColorCodeConverter.formatCmyk(ColorCodeConverter.rgbToCmyk(color)), "CMYK") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    applyColor(RgbColor(Random.nextInt(256), Random.nextInt(256), Random.nextInt(256)), "palette")
                }) { Text("随机取色") }
            }
        }

        // Palette grid
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("色板选色（点击色块直接填入上方所有格式）", style = MaterialTheme.typography.titleSmall)
            Text("灰阶 + 12 组 Material 色系色阶，点选后与 HEX/RGB/HSL/HSV/CMYK 同步", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ColorCodeConverter.paletteRows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    row.forEach { hex ->
                        val c = ColorCodeConverter.parseHex(hex)!!
                        val isSelected = ColorCodeConverter.toHex(c) == currentHex
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(red = c.r / 255f, green = c.g / 255f, blue = c.b / 255f))
                                .then(
                                    if (isSelected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(5.dp))
                                    else Modifier
                                )
                                .clickable { applyColor(c, "palette") }
                        )
                    }
                }
            }
        }

        Text("色码转换全部在本地完成，不联网。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun FormatFieldRow(
    label: String,
    hint: String,
    value: String,
    onChange: (String) -> Unit,
    isError: Boolean,
    onCopy: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontWeight = FontWeight.Bold) },
        supportingText = { Text(hint, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        isError = isError,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = LocalMonoFontFamily.current),
        trailingIcon = {
            IconButton(onClick = onCopy) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "复制$label", modifier = Modifier.size(18.dp))
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}

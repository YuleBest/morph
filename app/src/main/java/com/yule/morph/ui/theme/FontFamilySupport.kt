package com.yule.morph.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.yule.morph.R
import com.yule.morph.ui.FontOption
import java.io.File
import java.io.IOException
import top.yukonga.miuix.kmp.theme.TextStyles

val LocalMonoFontFamily = staticCompositionLocalOf<FontFamily?> { null }

private val VariableWeights = listOf(300, 400, 500, 600, 700, 800, 900)

@Composable
fun rememberAppUiFontFamily(fontOption: FontOption, customFontPath: String): FontFamily {
    val context = LocalContext.current
    return remember(fontOption, customFontPath, context) {
        when (fontOption) {
            FontOption.SYSTEM -> FontFamily.Default
            FontOption.GOOGLE_SANS_FLEX -> buildGoogleSansFlexFamily()
            FontOption.CUSTOM -> {
                val file = File(customFontPath)
                if (customFontPath.isNotBlank() && file.isFile && file.canRead()) {
                    buildVariableFileFamily(file)
                } else {
                    buildGoogleSansFlexFamily()
                }
            }
        }
    }
}

@Composable
fun rememberAppMonoFontFamily(
    enabled: Boolean,
    customEnabled: Boolean,
    customMonoPath: String
): FontFamily? {
    return remember(enabled, customEnabled, customMonoPath) {
        if (!enabled) {
            null
        } else if (customEnabled) {
            val file = File(customMonoPath)
            if (customMonoPath.isNotBlank() && file.isFile && file.canRead()) buildVariableFileFamily(file)
            else FontFamily.Monospace
        } else {
            FontFamily.Monospace
        }
    }
}

private fun buildGoogleSansFlexFamily(): FontFamily = FontFamily(
    VariableWeights.map { w ->
        Font(
            resId = R.font.google_sans_flex,
            weight = FontWeight(w),
            variationSettings = FontVariation.Settings(listOf(FontVariation.weight(w)))
        )
    }
)

private fun buildVariableFileFamily(file: File): FontFamily = FontFamily(
    VariableWeights.map { w ->
        Font(
            file = file,
            weight = FontWeight(w),
            variationSettings = FontVariation.Settings(listOf(FontVariation.weight(w)))
        )
    }
)

fun typographyWithFont(base: Typography, fontFamily: FontFamily): Typography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = fontFamily),
    displayMedium = base.displayMedium.copy(fontFamily = fontFamily),
    displaySmall = base.displaySmall.copy(fontFamily = fontFamily),
    headlineLarge = base.headlineLarge.copy(fontFamily = fontFamily),
    headlineMedium = base.headlineMedium.copy(fontFamily = fontFamily),
    headlineSmall = base.headlineSmall.copy(fontFamily = fontFamily),
    titleLarge = base.titleLarge.copy(fontFamily = fontFamily),
    titleMedium = base.titleMedium.copy(fontFamily = fontFamily),
    titleSmall = base.titleSmall.copy(fontFamily = fontFamily),
    bodyLarge = base.bodyLarge.copy(fontFamily = fontFamily),
    bodyMedium = base.bodyMedium.copy(fontFamily = fontFamily),
    bodySmall = base.bodySmall.copy(fontFamily = fontFamily),
    labelLarge = base.labelLarge.copy(fontFamily = fontFamily),
    labelMedium = base.labelMedium.copy(fontFamily = fontFamily),
    labelSmall = base.labelSmall.copy(fontFamily = fontFamily),
    displayLargeEmphasized = base.displayLargeEmphasized.copy(fontFamily = fontFamily),
    displayMediumEmphasized = base.displayMediumEmphasized.copy(fontFamily = fontFamily),
    displaySmallEmphasized = base.displaySmallEmphasized.copy(fontFamily = fontFamily),
    headlineLargeEmphasized = base.headlineLargeEmphasized.copy(fontFamily = fontFamily),
    headlineMediumEmphasized = base.headlineMediumEmphasized.copy(fontFamily = fontFamily),
    headlineSmallEmphasized = base.headlineSmallEmphasized.copy(fontFamily = fontFamily),
    titleLargeEmphasized = base.titleLargeEmphasized.copy(fontFamily = fontFamily),
    titleMediumEmphasized = base.titleMediumEmphasized.copy(fontFamily = fontFamily),
    titleSmallEmphasized = base.titleSmallEmphasized.copy(fontFamily = fontFamily),
    bodyLargeEmphasized = base.bodyLargeEmphasized.copy(fontFamily = fontFamily),
    bodyMediumEmphasized = base.bodyMediumEmphasized.copy(fontFamily = fontFamily),
    bodySmallEmphasized = base.bodySmallEmphasized.copy(fontFamily = fontFamily),
    labelLargeEmphasized = base.labelLargeEmphasized.copy(fontFamily = fontFamily),
    labelMediumEmphasized = base.labelMediumEmphasized.copy(fontFamily = fontFamily),
    labelSmallEmphasized = base.labelSmallEmphasized.copy(fontFamily = fontFamily),
)

fun miuixTextStylesWithFont(base: TextStyles, fontFamily: FontFamily): TextStyles = TextStyles(
    base.main.copy(fontFamily = fontFamily),
    base.paragraph.copy(fontFamily = fontFamily),
    base.body1.copy(fontFamily = fontFamily),
    base.body2.copy(fontFamily = fontFamily),
    base.button.copy(fontFamily = fontFamily),
    base.footnote1.copy(fontFamily = fontFamily),
    base.footnote2.copy(fontFamily = fontFamily),
    base.headline1.copy(fontFamily = fontFamily),
    base.headline2.copy(fontFamily = fontFamily),
    base.subtitle.copy(fontFamily = fontFamily),
    base.title1.copy(fontFamily = fontFamily),
    base.title2.copy(fontFamily = fontFamily),
    base.title3.copy(fontFamily = fontFamily),
    base.title4.copy(fontFamily = fontFamily),
)

/**
 * Copies a SAF-picked TTF/OTF font into internal storage (survives SAF permission revocation),
 * validates magic header and Typeface parsing before replacing any existing font.
 * Returns Pair(file, displayName) on success, or null on failure.
 */
fun copyCustomFontToInternal(context: Context, sourceUri: Uri, targetFileName: String): Pair<File, String>? {
    val resolver = context.contentResolver
    var displayName = targetFileName
    runCatching {
        resolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && !cursor.isNull(idx)) displayName = cursor.getString(idx).orEmpty().ifBlank { targetFileName }
            }
        }
    }
    return runCatching {
        val fontDir = File(context.filesDir, "fonts").apply { mkdirs() }
        val finalFile = File(fontDir, targetFileName)
        val tmpFile = File(fontDir, "$targetFileName.tmp")
        resolver.openInputStream(sourceUri)?.use { input ->
            val head = ByteArray(4096)
            val n = input.read(head)
            if (n < 4 || !com.yule.morph.ui.looksLikeTrueTypeFont(head.copyOf(n))) {
                throw IOException("所选文件不是有效的 TTF/OpenType 字体")
            }
            tmpFile.outputStream().use { out ->
                out.write(head, 0, n)
                input.copyTo(out, 64 * 1024)
            }
        } ?: throw IOException("无法读取所选文件")

        if (tmpFile.length() > 120L * 1024 * 1024) {
            tmpFile.delete()
            throw IOException("字体文件过大（超过 120MB）")
        }
        val tf = Typeface.createFromFile(tmpFile)
        if (tf == null) {
            tmpFile.delete()
            throw IOException("系统无法解析该字体文件")
        }
        if (finalFile.exists()) finalFile.delete()
        if (!tmpFile.renameTo(finalFile)) {
            tmpFile.copyTo(finalFile, overwrite = true)
            tmpFile.delete()
        }
        Pair(finalFile, displayName)
    }.getOrElse {
        runCatching { File(context.filesDir, "fonts/$targetFileName.tmp").delete() }
        null
    }
}

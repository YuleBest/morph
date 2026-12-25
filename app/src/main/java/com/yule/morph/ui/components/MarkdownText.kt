package com.yule.morph.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.markdownPadding
import com.yule.morph.ui.theme.LocalMonoFontFamily

/**
 * Markdown rendering powered by Mike Penz multiplatform-markdown-renderer (Apache-2.0, native Compose).
 * Uses NoOpImageTransformer by default so markdown image URLs never trigger network requests.
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Markdown(
        content = text,
        modifier = modifier.fillMaxWidth(),
        colors = markdownColor(
            text = textColor,
            codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
            inlineCodeBackground = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f),
            dividerColor = MaterialTheme.colorScheme.outlineVariant
        ),
        typography = markdownTypography(
            h1 = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            h2 = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            h3 = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            h4 = MaterialTheme.typography.titleMedium,
            h5 = MaterialTheme.typography.titleSmall,
            h6 = MaterialTheme.typography.titleSmall,
            text = MaterialTheme.typography.bodyLarge.copy(color = textColor),
            paragraph = MaterialTheme.typography.bodyLarge.copy(color = textColor),
            ordered = MaterialTheme.typography.bodyLarge.copy(color = textColor),
            bullet = MaterialTheme.typography.bodyLarge.copy(color = textColor),
            list = MaterialTheme.typography.bodyLarge.copy(color = textColor),
            code = MaterialTheme.typography.bodyMedium.copy(fontFamily = LocalMonoFontFamily.current),
            inlineCode = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = LocalMonoFontFamily.current,
                fontSize = MaterialTheme.typography.bodyMedium.fontSize
            ),
            textLink = TextLinkStyles(
                style = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    textDecoration = TextDecoration.Underline
                ).toSpanStyle()
            )
        ),
        padding = markdownPadding(
            block = 3.dp,
            list = 4.dp,
            listItemTop = 2.dp,
            listItemBottom = 2.dp,
            codeBlock = PaddingValues(10.dp)
        )
    )
}

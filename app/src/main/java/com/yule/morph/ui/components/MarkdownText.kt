package com.yule.morph.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.MarkdownColors
import com.mikepenz.markdown.model.MarkdownPadding
import com.mikepenz.markdown.model.MarkdownTypography
import com.mikepenz.markdown.model.StreamingMarkdownState
import com.mikepenz.markdown.model.markdownPadding
import com.mikepenz.markdown.model.rememberStreamingMarkdownState
import com.yule.morph.agent.core.computeAppendDelta
import com.yule.morph.ui.theme.LocalMonoFontFamily
import kotlinx.coroutines.delay

/**
 * Markdown rendering powered by Mike Penz multiplatform-markdown-renderer (Apache-2.0, native Compose).
 * NoOpImageTransformer is default, so markdown image URLs never trigger network requests.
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
        colors = morphColors(textColor),
        typography = morphTypography(textColor),
        padding = morphPadding()
    )
}

/**
 * True streaming Markdown powered by the library's incremental StreamingMarkdownState:
 * completed AST blocks stay mounted while only the unstable tail is re-parsed. The same composable
 * and StreamingMarkdownState instance is used during streaming AND after commit, eliminating
 * plain-text -> Markdown swaps and end-of-stream height jumps.
 */
@Composable
fun StreamingMarkdownAnswer(
    turnKey: String,
    finalText: String,
    liveTargetText: String,
    isLive: Boolean,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    var generation by remember(turnKey) { mutableIntStateOf(0) }
    key(turnKey, generation) {
        val smState = rememberStreamingMarkdownState()
        val finalState by rememberUpdatedState(finalText)
        val liveState by rememberUpdatedState(liveTargetText)
        val isLiveState by rememberUpdatedState(isLive)

        LaunchedEffect(smState) {
            var fed = ""
            while (true) {
                val live = isLiveState
                val target = if (live) liveState else finalState.ifEmpty { liveState }
                val delta = computeAppendDelta(fed, target)
                if (delta == null) {
                    // Non-prefix change (e.g. retry reset): recreate StreamingMarkdownState cleanly.
                    generation++
                    return@LaunchedEffect
                }
                if (delta.isEmpty()) {
                    if (!live) return@LaunchedEffect
                    delay(25)
                    continue
                }
                if (!live) {
                    // Catch up any tiny remainder at commit and stop polling.
                    smState.append(delta)
                    return@LaunchedEffect
                } else {
                    // Smooth incremental feed: 1..24 chars per ~20ms tick, adaptive catch-up on bursts.
                    val step = (delta.length / 5).coerceIn(1, 24)
                    var end = step.coerceAtMost(delta.length)
                    if (end < delta.length && delta[end - 1].isHighSurrogate()) end = (end - 1).coerceAtLeast(1)
                    val piece = delta.substring(0, end)
                    smState.append(piece)
                    fed += piece
                    delay(20)
                }
            }
        }

        Markdown(
            streamingMarkdownState = smState,
            modifier = modifier.fillMaxWidth(),
            colors = morphColors(textColor),
            typography = morphTypography(textColor),
            padding = morphPadding()
        )
    }
}

@Composable
private fun morphColors(textColor: Color): MarkdownColors = markdownColor(
    text = textColor,
    codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
    inlineCodeBackground = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f),
    dividerColor = MaterialTheme.colorScheme.outlineVariant
)

@Composable
private fun morphTypography(textColor: Color): MarkdownTypography = markdownTypography(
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
)

@Composable
private fun morphPadding(): MarkdownPadding = markdownPadding(
    block = 3.dp,
    list = 4.dp,
    listItemTop = 2.dp,
    listItemBottom = 2.dp,
    codeBlock = PaddingValues(10.dp)
)

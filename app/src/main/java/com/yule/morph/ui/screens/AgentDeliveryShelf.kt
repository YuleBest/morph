package com.yule.morph.ui.screens

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yule.morph.agent.tools.DeliveryUiItem
import com.yule.morph.agent.tools.SessionDeliveryState
import com.yule.morph.agent.tools.summarizeDeliveryFormats
import com.yule.morph.job.FileActions
import com.yule.morph.job.TaskQueueRepository
import java.io.File

@Composable
internal fun DeliveryShelf(state: SessionDeliveryState) {
    val context = LocalContext.current
    val allTasks by TaskQueueRepository.tasks.collectAsState()

    // Default collapsed: only shows count + grouped format summary, expandable with smooth animation.
    var expanded by remember(state.sourceMessageId, state.items.size) { mutableStateOf(false) }
    val summaryText = remember(state.items) { summarizeDeliveryFormats(state.items) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text("交付", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary)
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "交付文件（${state.items.size}）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (expanded) "收起" else "展开",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Text(
            text = summaryText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(top = 8.dp)
        )

        AnimatedContent(
            targetState = expanded,
            transitionSpec = {
                (fadeIn(tween(200)) + expandVertically(tween(260, easing = FastOutSlowInEasing))) togetherWith
                    (fadeOut(tween(140)) + shrinkVertically(tween(220, easing = FastOutSlowInEasing)))
            },
            label = "deliveryShelfExpand"
        ) { isExp ->
            if (isExp) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.note.isNotBlank()) {
                        Text(
                            text = state.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.items.forEach { item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(MaterialTheme.colorScheme.surfaceBright)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sizeStr = if (item.sizeBytes >= 0) " · ${FileActions.formatBytes(item.sizeBytes)}" else ""
                                Text(
                                    text = "${item.format}$sizeStr",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                                if (item.path.isNotBlank()) {
                                    Text(
                                        text = item.path,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                val liveTask = remember(allTasks, item.refId) {
                                    if (item.kind == "task") allTasks.firstOrNull { it.id == item.refId } else null
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(onClick = {
                                        val ok = if (liveTask != null && item.uri.isNotBlank()) {
                                            FileActions.openOutput(context, liveTask) || openUriDirect(context, item.uri, item.name)
                                        } else openUriDirect(context, item.uri, item.name)
                                        if (!ok) Toast.makeText(context, "未找到能打开该文件的 App", Toast.LENGTH_SHORT).show()
                                    }) {
                                        Text("打开")
                                    }
                                    FilledTonalButton(onClick = {
                                        val ok = if (liveTask != null) {
                                            FileActions.shareOutput(context, liveTask) || shareUriDirect(context, item.uri, item.name)
                                        } else shareUriDirect(context, item.uri, item.name)
                                        if (!ok) Toast.makeText(context, "分享失败", Toast.LENGTH_SHORT).show()
                                    }) {
                                        Text("分享")
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.width(0.dp))
            }
        }
    }
}

private fun shareableUri(context: android.content.Context, uriString: String): Uri? {
    val parsed = Uri.parse(uriString)
    if (parsed.scheme == "file") {
        val file = parsed.path?.let { File(it) } ?: return null
        return runCatching {
            androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }
    return parsed
}

private fun openUriDirect(context: android.content.Context, uriString: String, name: String): Boolean {
    if (uriString.isBlank()) return false
    val uri = shareableUri(context, uriString) ?: return false
    return try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, FileActions.guessMimeFromName(name))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("delivered_file", uri)
        }
        context.startActivity(Intent.createChooser(intent, "打开文件"))
        true
    } catch (_: Exception) {
        false
    }
}

private fun shareUriDirect(context: android.content.Context, uriString: String, name: String): Boolean {
    if (uriString.isBlank()) return false
    val uri = shareableUri(context, uriString) ?: return false
    return try {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = FileActions.guessMimeFromName(name)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("delivered_file", uri)
        }
        context.startActivity(Intent.createChooser(intent, "分享文件"))
        true
    } catch (_: Exception) {
        false
    }
}

package com.yule.morph.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A home tool row with Material 3 long-press context menu (Favorite / Unfavorite, Open now, Cancel).
 * M3SegmentedItem renders its own native shapes with no outer clipping wrapper.
 */
@Composable
fun LongPressToolMenuRow(
    index: Int,
    count: Int,
    title: String,
    summary: String?,
    isFavorite: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        M3SegmentedItem(
            index = index,
            count = count,
            title = title,
            summary = summary,
            onClick = onOpen,
            onLongClick = { menuOpen = true },
            trailing = {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(if (isFavorite) "取消收藏" else "收藏") },
                onClick = {
                    menuOpen = false
                    onToggleFavorite()
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.StarBorder else Icons.Rounded.Star,
                        contentDescription = null
                    )
                }
            )
            DropdownMenuItem(
                text = { Text("立即使用") },
                onClick = {
                    menuOpen = false
                    onOpen()
                },
                leadingIcon = {
                    Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                }
            )
            DropdownMenuItem(
                text = { Text("取消") },
                onClick = { menuOpen = false },
                leadingIcon = {
                    Icon(imageVector = Icons.Rounded.Close, contentDescription = null)
                }
            )
        }
    }
}

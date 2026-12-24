package com.yule.morph.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.ChevronRight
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.LocalUiMode
import com.yule.morph.ui.UiMode
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.ListPopupDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowListPopup

/**
 * A home tool row with native long-press context menu (Favorite / Unfavorite, Open now, Cancel).
 * Uses M3 SegmentedListItem shapes directly on Material (no outer clipping wrapper), and
 * Miuix WindowListPopup context menu on Miuix.
 */
@OptIn(ExperimentalFoundationApi::class)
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
    val closeMenu = { menuOpen = false }
    val toggleFavAction = {
        menuOpen = false
        onToggleFavorite()
    }
    val useNowAction = {
        menuOpen = false
        onOpen()
    }

    if (LocalUiMode.current == UiMode.Material) {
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (isFavorite) "取消收藏" else "收藏") },
                    onClick = toggleFavAction,
                    leadingIcon = {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.StarBorder else Icons.Rounded.Star,
                            contentDescription = null
                        )
                    }
                )
                DropdownMenuItem(
                    text = { Text("立即使用") },
                    onClick = useNowAction,
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                    }
                )
                DropdownMenuItem(
                    text = { Text("取消") },
                    onClick = closeMenu,
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.Close, contentDescription = null)
                    }
                )
            }
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) {
            BasicComponent(
                title = title,
                summary = summary,
                modifier = Modifier.combinedClickable(
                    onClick = onOpen,
                    onLongClick = { menuOpen = true }
                ),
                endActions = {
                    Icon(
                        imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(20.dp)
                    )
                },
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
            )

            WindowListPopup(
                show = menuOpen,
                popupModifier = Modifier,
                popupPositionProvider = ListPopupDefaults.contextMenuPositionProvider,
                alignment = PopupPositionProvider.Align.BottomStart,
                enableWindowDim = false,
                onDismissRequest = { menuOpen = false },
                onDismissFinished = { },
                maxHeight = 320.dp,
                minWidth = 200.dp,
                content = {
                    Column(modifier = Modifier.width(210.dp).padding(vertical = 6.dp)) {
                        BasicComponent(
                            title = if (isFavorite) "取消收藏" else "收藏",
                            startAction = {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Favorites.toImageVector(),
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            onClick = toggleFavAction
                        )
                        BasicComponent(
                            title = "立即使用",
                            onClick = useNowAction
                        )
                        BasicComponent(
                            title = "取消",
                            onClick = closeMenu
                        )
                    }
                }
            )
        }
    }
}

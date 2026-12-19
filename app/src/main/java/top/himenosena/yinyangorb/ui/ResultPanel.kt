package top.himenosena.yinyangorb.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.himenosena.yinyangorb.R
import top.himenosena.yinyangorb.core.common.Thresholds

private const val ZOOM_STEP = 1.25f
private const val ZOOM_MIN = 0.5f
private const val ZOOM_MAX = 4f
private const val ROTATE_STEP = 90f

/**
 * 取词框：全屏透明 Scrim 捕“点框外”，卡片居中。
 * 结构自上而下：右上角关闭、文本框（最多 5 行可滚动）、取词功能行、截图预览、截图功能行。
 */
@Composable
fun ResultPanelContent(
    state: ResultPanelUiState,
    onCopyText: (String?) -> Unit,
    onCopyImage: () -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    onOutsideClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp
    val wide = screenWidthDp >= Thresholds.WIDE_SCREEN_DP
    val panelModifier = if (wide) {
        Modifier.width((screenWidthDp * Thresholds.WIDE_SCREEN_WIDTH_FRACTION).dp)
    } else {
        Modifier.fillMaxWidth().padding(horizontal = Thresholds.PORTRAIT_HORIZONTAL_MARGIN_DP.dp)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onOutsideClick() })
            }
            .testTag("result_scrim"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = panelModifier
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { /* 吞掉面板内点击，避免触发点框外 */ })
                }
                .testTag("result_panel"),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("result_close")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.result_close)
                        )
                    }
                }

                state.hint?.let { hint ->
                    Text(
                        text = hintText(hint),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                            .testTag("result_hint")
                    )
                }

                val resultTextStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 32.sp,
                    lineHeight = 48.sp
                )
                val lineHeight = resultTextStyle.lineHeight
                val maxTextHeight = with(LocalDensity.current) {
                    (lineHeight * Thresholds.RESULT_MAX_LINES).toDp()
                }
                val displayText = if (state.text.isEmpty()) {
                    stringResource(R.string.result_empty)
                } else {
                    state.text
                }
                var selected by remember(state.text) { mutableStateOf(emptySet<Int>()) }
                var textLayout by remember(state.text) { mutableStateOf<TextLayoutResult?>(null) }
                val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                val maxHeightPx = with(LocalDensity.current) { maxTextHeight.toPx() }
                val selectionInput = if (state.text.isNotEmpty()) {
                    Modifier.pointerInput(state.text) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val layout = textLayout ?: return@awaitEachGesture
                            val text = state.text
                            val length = text.length
                            if (length == 0) return@awaitEachGesture
                            val anchor = layout.getOffsetForPosition(down.position).coerceIn(0, length - 1)
                            if (text[anchor] == '\n') return@awaitEachGesture
                            val overflow = layout.size.height > maxHeightPx + 0.5f
                            val initialSelected = selected
                            val targetSelected = anchor !in initialSelected
                            fun currentIndex(position: Offset): Int =
                                layout.getOffsetForPosition(position).coerceIn(0, length - 1)

                            if (overflow) {
                                // 文本超出 5 行时保留竖向滚动；仅点击选中/取消单个字符，不拦截滑动
                                var moved = false
                                var lastPosition = down.position
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        moved = true
                                    }
                                    lastPosition = change.position
                                    if (!change.pressed) break
                                }
                                if (!moved) {
                                    selected = applySelectionRange(
                                        text = text,
                                        initialSelected = initialSelected,
                                        anchorIndex = anchor,
                                        currentIndex = anchor,
                                        targetSelected = targetSelected
                                    )
                                }
                                return@awaitEachGesture
                            }
                            selected = applySelectionRange(text, initialSelected, anchor, anchor, targetSelected)
                            down.consume()
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                selected = applySelectionRange(
                                    text = text,
                                    initialSelected = initialSelected,
                                    anchorIndex = anchor,
                                    currentIndex = currentIndex(change.position),
                                    targetSelected = targetSelected
                                )
                                change.consume()
                            }
                        }
                    }
                } else {
                    Modifier
                }
                Text(
                    text = displayText,
                    style = resultTextStyle,
                    color = if (state.text.isEmpty()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    onTextLayout = { textLayout = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxTextHeight)
                        .verticalScroll(rememberScrollState())
                        .then(selectionInput)
                        .drawWithContent {
                            drawContent()
                            val layout = textLayout
                            if (layout != null && selected.isNotEmpty()) {
                                for (run in selectionRuns(state.text, selected)) {
                                    val startBox = layout.getBoundingBox(run.start)
                                    val endBox = layout.getBoundingBox(run.endExclusive - 1)
                                    val left = minOf(startBox.left, endBox.left)
                                    val right = maxOf(startBox.right, endBox.right)
                                    val top = minOf(startBox.top, endBox.top)
                                    val bottom = maxOf(startBox.bottom, endBox.bottom)
                                    if (right > left) {
                                        drawRect(
                                            color = highlightColor,
                                            topLeft = Offset(left, top),
                                            size = Size(right - left, bottom - top)
                                        )
                                    }
                                }
                            }
                        }
                        .testTag("result_text")
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.saved) {
                        Text(
                            text = stringResource(R.string.result_saved),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("result_saved_label")
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            val selectedPayload = if (selected.isEmpty()) {
                                null
                            } else {
                                selectedText(state.text, selected)
                            }
                            onCopyText(selectedPayload)
                        },
                        modifier = Modifier.testTag("result_copy_text")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.result_copy_text))
                    }
                }

                if (state.imagePng != null) {
                    val imageBitmap = remember(state.imagePng) {
                        runCatching {
                            BitmapFactory.decodeByteArray(state.imagePng, 0, state.imagePng.size)?.asImageBitmap()
                        }.getOrNull()
                    }
                    var previewOpen by remember { mutableStateOf(false) }
                    var rotation by remember { mutableFloatStateOf(0f) }
                    var scale by remember { mutableFloatStateOf(1f) }

                    if (imageBitmap != null) {
                        if (!previewOpen) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { previewOpen = true }
                                    .testTag("result_preview"),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = stringResource(R.string.result_preview_open),
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black)
                                    .testTag("result_preview_large"),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = stringResource(R.string.result_preview_title),
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                            rotationZ = rotation
                                        }
                                        .testTag("result_preview_image")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { rotation -= ROTATE_STEP },
                                    modifier = Modifier.testTag("preview_rotate_left")
                                ) {
                                    Icon(
                                        Icons.Default.RotateLeft,
                                        contentDescription = stringResource(R.string.result_preview_rotate_left)
                                    )
                                }
                                IconButton(
                                    onClick = { rotation += ROTATE_STEP },
                                    modifier = Modifier.testTag("preview_rotate_right")
                                ) {
                                    Icon(
                                        Icons.Default.RotateRight,
                                        contentDescription = stringResource(R.string.result_preview_rotate_right)
                                    )
                                }
                                IconButton(
                                    onClick = { scale = (scale * ZOOM_STEP).coerceAtMost(ZOOM_MAX) },
                                    modifier = Modifier.testTag("preview_zoom_in")
                                ) {
                                    Icon(
                                        Icons.Default.ZoomIn,
                                        contentDescription = stringResource(R.string.result_preview_zoom_in)
                                    )
                                }
                                IconButton(
                                    onClick = { scale = (scale / ZOOM_STEP).coerceAtLeast(ZOOM_MIN) },
                                    modifier = Modifier.testTag("preview_zoom_out")
                                ) {
                                    Icon(
                                        Icons.Default.ZoomOut,
                                        contentDescription = stringResource(R.string.result_preview_zoom_out)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        rotation = 0f
                                        scale = 1f
                                    },
                                    modifier = Modifier.testTag("preview_reset")
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = stringResource(R.string.result_preview_reset)
                                    )
                                }
                                IconButton(
                                    onClick = { previewOpen = false },
                                    modifier = Modifier.testTag("preview_close")
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(R.string.result_preview_close)
                                    )
                                }
                            }
                        }
                    }

                    if (state.canSave) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onCopyImage,
                                modifier = Modifier.testTag("result_copy_image")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.result_copy_image))
                            }
                            TextButton(
                                onClick = onSave,
                                modifier = Modifier.testTag("result_save")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.result_save_image))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "",
                    modifier = Modifier.height(0.dp),
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

@Composable
private fun hintText(hint: ResultHint): String = when (hint) {
    ResultHint.PROTECTED_PAGE -> stringResource(R.string.result_protected_hint)
}

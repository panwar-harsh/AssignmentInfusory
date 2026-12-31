package com.example.myapplication.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.myapplication.R
import kotlin.math.hypot
import kotlin.math.roundToInt

private val BorderNormal = Color(0xFF7DD3FC)
private val BorderInteract = Color(0xFFFBBF24)
private val ChipIdle = Color(0xFF243044)
private val ChipInteract = Color(0xFFB45309)
private val ChipLabels = Color(0xFF0F766E)
private val ChipClose = Color(0xFF7F1D1D)

@Composable
fun ModelContainer(
    state: ModelContainerState,
    zIndex: Float,
    screenWidth: Float,
    screenHeight: Float,
    onBringToFront: () -> Unit,
    onMovedOrResized: () -> Unit,
    onRotate: (dx: Float, dy: Float) -> Unit,
    onZoom: (scale: Float) -> Unit,
    onClose: () -> Unit,
) {
    val density = LocalDensity.current
    val widthDp = with(density) { state.width.toDp() }
    val heightDp = with(density) { state.height.toDp() }
    val borderColor = if (state.interactionMode) BorderInteract else BorderNormal
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.White.toArgb()
            textSize = with(density) { 11.sp.toPx() }
        }
    }
    val linePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0xFFE8EEF7).toArgb()
            strokeWidth = with(density) { 1.5.dp.toPx() }
            style = Paint.Style.STROKE
        }
    }
    val fillPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0xCC11151C).toArgb()
            style = Paint.Style.FILL
        }
    }
    val dotPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0xFF7DD3FC).toArgb()
            style = Paint.Style.FILL
        }
    }

    Box(
        modifier = Modifier
            .zIndex(zIndex)
            .offset { IntOffset(state.x.roundToInt(), state.y.roundToInt()) }
            .size(widthDp, heightDp)
            .border(2.dp, borderColor, RoundedCornerShape(12.dp))
            .pointerInput(state.id, state.interactionMode, screenWidth, screenHeight) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    onBringToFront()
                    var lastRoot = Offset(state.x, state.y) + down.position
                    var pinching = false
                    var pinchStart = 1f
                    var startW = state.width
                    var startH = state.height

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            val distance = hypot(
                                pressed[0].position.x - pressed[1].position.x,
                                pressed[0].position.y - pressed[1].position.y,
                            ).coerceAtLeast(1f)
                            if (!pinching) {
                                pinching = true
                                pinchStart = distance
                                startW = state.width
                                startH = state.height
                            }
                            val scale = distance / pinchStart
                            if (state.interactionMode) {
                                onZoom(scale)
                                pinchStart = distance
                            } else {
                                resizeKeepingCenter(
                                    state = state,
                                    scale = scale,
                                    startW = startW,
                                    startH = startH,
                                    screenWidth = screenWidth,
                                    screenHeight = screenHeight,
                                    minSize = 140.dp.toPx(),
                                )
                                onMovedOrResized()
                            }
                            pressed.forEach { if (it.positionChanged()) it.consume() }
                        } else if (!pinching) {
                            val change = pressed.first()
                            val root = Offset(state.x, state.y) + change.position
                            val dx = root.x - lastRoot.x
                            val dy = root.y - lastRoot.y
                            lastRoot = root
                            if (state.interactionMode) {
                                onRotate(dx, dy)
                            } else {
                                moveContainer(state, dx, dy, screenWidth, screenHeight, 48.dp.toPx())
                                onMovedOrResized()
                            }
                            if (change.positionChanged()) change.consume()
                        } else {
                            pinching = false
                            val change = pressed.first()
                            lastRoot = Offset(state.x, state.y) + change.position
                        }
                    }
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
        ) {
            Text(
                text = state.title,
                color = Color(0xFFE8EEF7),
                fontSize = 12.sp,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ChromeButton(
                    text = stringResource(
                        if (state.interactionMode) R.string.interaction_on else R.string.interaction,
                    ),
                    color = if (state.interactionMode) ChipInteract else ChipIdle,
                    modifier = Modifier.weight(1f),
                    onClick = { state.interactionMode = !state.interactionMode },
                )
                ChromeButton(
                    text = stringResource(if (state.labelsVisible) R.string.labels_on else R.string.labels),
                    color = if (state.labelsVisible) ChipLabels else ChipIdle,
                    modifier = Modifier.weight(1f),
                    onClick = { state.labelsVisible = !state.labelsVisible },
                )
                ChromeButton(
                    text = stringResource(R.string.close),
                    color = ChipClose,
                    modifier = Modifier.weight(1f),
                    onClick = onClose,
                )
            }
        }

        if (!state.ready) {
            Text(
                text = stringResource(R.string.loading),
                color = Color(0xFFB8C0CC),
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (state.labels.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padX = 6.dp.toPx()
                val padY = 4.dp.toPx()
                val radius = 4.dp.toPx()
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    native.save()
                    native.clipRect(0f, 0f, size.width, size.height)
                    state.labels.forEach { label ->
                        val anchorX = label.anchorX - state.x
                        val anchorY = label.anchorY - state.y
                        val labelX = label.labelX - state.x
                        val labelY = label.labelY - state.y
                        val textWidth = labelPaint.measureText(label.text)
                        val metrics = labelPaint.fontMetrics
                        val textHeight = metrics.descent - metrics.ascent
                        val left = labelX
                        val top = labelY - textHeight
                        val right = left + textWidth + padX * 2
                        val bottom = labelY + padY
                        native.drawLine(anchorX, anchorY, left, (top + bottom) / 2f, linePaint)
                        native.drawCircle(anchorX, anchorY, 3.dp.toPx(), dotPaint)
                        native.drawRoundRect(left, top - padY, right, bottom, radius, radius, fillPaint)
                        native.drawText(label.text, left + padX, labelY - metrics.descent, labelPaint)
                    }
                    native.restore()
                }
            }
        }
    }
}

@Composable
private fun ChromeButton(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 11.sp,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier
            .background(color, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
    )
}

private fun moveContainer(
    state: ModelContainerState,
    dx: Float,
    dy: Float,
    screenWidth: Float,
    screenHeight: Float,
    keep: Float,
) {
    state.x = (state.x + dx).coerceIn(keep - state.width, screenWidth - keep)
    state.y = (state.y + dy).coerceIn(keep - state.height, screenHeight - keep)
}

private fun resizeKeepingCenter(
    state: ModelContainerState,
    scale: Float,
    startW: Float,
    startH: Float,
    screenWidth: Float,
    screenHeight: Float,
    minSize: Float,
) {
    val newW = (startW * scale).coerceIn(minSize, screenWidth * 0.96f)
    val newH = (startH * scale).coerceIn(minSize, screenHeight * 0.92f)
    val cx = state.x + state.width / 2f
    val cy = state.y + state.height / 2f
    state.width = newW
    state.height = newH
    state.x = cx - newW / 2f
    state.y = cy - newH / 2f
}

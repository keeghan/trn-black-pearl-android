package com.example.trnblackpearl.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trnblackpearl.domain.dsp.BiquadMath
import com.example.trnblackpearl.domain.dsp.HeadroomResult
import com.example.trnblackpearl.domain.model.CurvePoint
import com.example.trnblackpearl.domain.model.CurveVisibility
import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.ui.theme.EqCeilingAmber
import com.example.trnblackpearl.ui.theme.EqClippingRed
import com.example.trnblackpearl.ui.theme.EqCurveBlue
import com.example.trnblackpearl.ui.theme.EqMeasGreen
import com.example.trnblackpearl.ui.theme.EqRawOrange
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

private val FREQ_GRID_LINES = listOf(20, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 20000)
private val FREQ_GRID_LABELS = mapOf(
    20 to "20",
    50 to "50",
    100 to "100",
    200 to "200",
    500 to "500",
    1000 to "1k",
    2000 to "2k",
    5000 to "5k",
    10000 to "10k",
    20000 to "20k"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqGraphCard(
    filters: List<EqBand>,
    activeBandIndex: Int,
    headroom: HeadroomResult,
    targetCurve: List<CurvePoint>?,
    measurementCurve: List<CurvePoint>?,
    visibility: CurveVisibility,
    enabled: Boolean,
    onBandSelected: (Int) -> Unit,
    onBandDragged: (Int, Double, Double) -> Unit,
    onBandQChanged: (Int, Double) -> Unit,
    onToggleLegend: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val gridBaseColor = colorScheme.onSurface
    val textMeasurer = rememberTextMeasurer()

    val cachedCoeffs = remember(filters) {
        filters.filter { it.enabled }.map { band ->
            BiquadMath.calculateCoeffs(band.type, band.freq, band.q, band.gain)
        }
    }

    val maxDbScale = remember(cachedCoeffs, targetCurve, measurementCurve, visibility) {
        var maxVal = 18.0
        if (visibility.eq) {
            for (i in 0..120) {
                val freq = 20.0 * 1000.0.pow(i / 120.0)
                maxVal = max(maxVal, abs(BiquadMath.combinedResponseDb(cachedCoeffs, freq)))
            }
        }
        if (measurementCurve != null) {
            for (pt in measurementCurve) {
                if (pt.freqHz < 20.0 || pt.freqHz > 20000.0) continue
                if (visibility.raw) maxVal = max(maxVal, abs(pt.db))
                if (visibility.eqMeas) {
                    val eqDb = pt.db + BiquadMath.combinedResponseDb(cachedCoeffs, pt.freqHz)
                    maxVal = max(maxVal, abs(eqDb))
                }
            }
        }
        if (targetCurve != null && visibility.target) {
            for (pt in targetCurve) {
                maxVal = max(maxVal, abs(pt.db))
            }
        }
        max(18.0, ceil(maxVal / 6.0) * 6.0)
    }

    val currentFilters by rememberUpdatedState(filters)
    val currentActiveIdx by rememberUpdatedState(activeBandIndex)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentMaxDb by rememberUpdatedState(maxDbScale)
    val currentOnSelect by rememberUpdatedState(onBandSelected)
    val currentOnDrag by rememberUpdatedState(onBandDragged)
    val currentOnQ by rememberUpdatedState(onBandQChanged)
    val currentVis by rememberUpdatedState(visibility)

    val labelStyle = remember(gridBaseColor) {
        TextStyle(
            color = gridBaseColor.copy(alpha = 0.52f),
            fontSize = 10.sp
        )
    }

    val curveColor = if (headroom.isClipping) EqClippingRed else EqCurveBlue
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colorScheme.surface)
            .border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(top = 6.dp, bottom = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        val hitRadiusPx = 28.dp.toPx()
                        val hitRadiusSq = hitRadiusPx * hitRadiusPx

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!currentEnabled || !currentVis.eq) return@awaitEachGesture
                            val leftInset = 40.dp.toPx()
                            val rightInset = 8.dp.toPx()
                            val plotW = (size.width.toFloat() - leftInset - rightInset).coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val maxDb = currentMaxDb

                            fun fToX(f: Double): Float =
                                leftInset + (plotW * log10(f.coerceAtLeast(1.0) / 20.0) / 3.0).toFloat()

                            fun dbToY(db: Double): Float =
                                ((h / 2.0) - (db / maxDb) * (h / 2.0)).toFloat()

                            fun xToF(x: Float): Double =
                                20.0 * 1000.0.pow(((x - leftInset).coerceIn(0f, plotW) / plotW).toDouble())

                            fun yToDb(y: Float): Double =
                                ((h / 2.0) - y) / (h / 2.0) * maxDb

                            var bestIdx = -1
                            var minDistSq = hitRadiusSq
                            val bands = currentFilters
                            for (i in bands.indices) {
                                val band = bands[i]
                                if (!band.enabled) continue
                                val dx = fToX(band.freq) - down.position.x
                                val dy = dbToY(band.gain) - down.position.y
                                val distSq = dx * dx + dy * dy
                                if (distSq <= minDistSq) {
                                    minDistSq = distSq
                                    bestIdx = i
                                }
                            }

                            var draggingIdx = bestIdx
                            if (draggingIdx != -1) {
                                currentOnSelect(draggingIdx)
                            }

                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size >= 2) {
                                    // Two-finger pinch adjusts active band Q
                                    draggingIdx = -1
                                    val zoom = event.calculateZoom()
                                    if (abs(zoom - 1f) > 0.01f) {
                                        val active = currentFilters.getOrNull(currentActiveIdx)
                                        if (active != null && !active.lockQ) {
                                            val deltaQ = (zoom - 1f) * 2.5
                                            val newQ = (active.q + deltaQ)
                                                .coerceIn(BiquadMath.MIN_Q, BiquadMath.MAX_Q)
                                            currentOnQ(currentActiveIdx, newQ)
                                        }
                                        event.changes.forEach { it.consume() }
                                    }
                                } else if (pressed.size == 1 && draggingIdx != -1) {
                                    val ptr = pressed[0]
                                    val band = currentFilters.getOrNull(draggingIdx)
                                    if (band != null) {
                                        val newFreq = if (band.lockFreq) {
                                            band.freq
                                        } else {
                                            xToF(ptr.position.x).coerceIn(BiquadMath.MIN_FREQ, BiquadMath.MAX_FREQ)
                                        }
                                        val newGain = if (band.lockGain) {
                                            band.gain
                                        } else {
                                            yToDb(ptr.position.y).coerceIn(BiquadMath.MIN_GAIN_DB, BiquadMath.MAX_GAIN_DB)
                                        }
                                        currentOnDrag(draggingIdx, newFreq, newGain)
                                        ptr.consume()
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                if (w <= 1f || h <= 1f) return@Canvas
                val leftInset = 40.dp.toPx()
                val rightInset = 8.dp.toPx()
                val plotW = (w - leftInset - rightInset).coerceAtLeast(1f)

                fun fToX(f: Double): Float =
                    leftInset + (plotW * log10(f.coerceAtLeast(1.0) / 20.0) / 3.0).toFloat()

                fun xToF(x: Float): Double =
                    20.0 * 1000.0.pow(((x - leftInset).coerceIn(0f, plotW) / plotW).toDouble())

                fun dbToY(db: Double): Float =
                    ((h / 2.0) - (db / maxDbScale) * (h / 2.0)).toFloat()

                // 1. Horizontal dB grid lines & labels
                var db = maxDbScale.toInt()
                val minDb = -maxDbScale.toInt()
                while (db >= minDb) {
                    val y = dbToY(db.toDouble())
                    val alpha = if (db == 0) 0.30f else 0.08f
                    drawLine(
                        color = gridBaseColor.copy(alpha = alpha),
                        start = Offset(leftInset, y),
                        end = Offset(w - rightInset, y),
                        strokeWidth = if (db == 0) 1.5f else 1f
                    )
                    if (db != 0) {
                        val measured = textMeasurer.measure("$db dB", labelStyle)
                        val labelY = if (db < 0) {
                            (y - measured.size.height - 2f).coerceAtLeast(0f)
                        } else {
                            (y + 2f).coerceAtMost(h - measured.size.height)
                        }
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(4.dp.toPx(), labelY)
                        )
                    }
                    db -= 6
                }

                // 2. Vertical frequency grid lines & labels
                var lastLabelRightX = leftInset - 4.dp.toPx()
                for (f in FREQ_GRID_LINES) {
                    val x = fToX(f.toDouble())
                    drawLine(
                        color = gridBaseColor.copy(alpha = 0.07f),
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 1f
                    )
                    val label = FREQ_GRID_LABELS[f] ?: continue
                    val measured = textMeasurer.measure(label, labelStyle)
                    val xPos = (x - measured.size.width / 2f)
                        .coerceIn(leftInset, (w - measured.size.width - 2.dp.toPx()).coerceAtLeast(leftInset))
                    // Avoid overlapping previous label on narrow screens
                    if (xPos >= lastLabelRightX) {
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(xPos, h - measured.size.height - 3.dp.toPx())
                        )
                        lastLabelRightX = xPos + measured.size.width + 6.dp.toPx()
                    }
                }

                // 3. Target curve
                if (targetCurve != null && visibility.target) {
                    val path = Path()
                    var started = false
                    for (pt in targetCurve) {
                        if (pt.freqHz < 20.0 || pt.freqHz > 20000.0) continue
                        val x = fToX(pt.freqHz)
                        val y = dbToY(pt.db)
                        if (!started) {
                            path.moveTo(x, y)
                            started = true
                        } else {
                            path.lineTo(x, y)
                        }
                    }
                    if (started) {
                        drawPath(
                            path = path,
                            color = gridBaseColor.copy(alpha = 0.35f),
                            style = Stroke(width = 2.dp.toPx(), pathEffect = dashEffect)
                        )
                    }
                }

                // 4. Raw measurement curve
                if (measurementCurve != null && visibility.raw) {
                    val path = Path()
                    var started = false
                    for (pt in measurementCurve) {
                        if (pt.freqHz < 20.0 || pt.freqHz > 20000.0) continue
                        val x = fToX(pt.freqHz)
                        val y = dbToY(pt.db)
                        if (!started) {
                            path.moveTo(x, y)
                            started = true
                        } else {
                            path.lineTo(x, y)
                        }
                    }
                    if (started) {
                        drawPath(
                            path = path,
                            color = EqRawOrange.copy(alpha = 0.45f),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                // 5. EQ'd compensated measurement curve
                if (measurementCurve != null && visibility.eqMeas) {
                    val path = Path()
                    var started = false
                    for (pt in measurementCurve) {
                        if (pt.freqHz < 20.0 || pt.freqHz > 20000.0) continue
                        val eqDb = pt.db + BiquadMath.combinedResponseDb(cachedCoeffs, pt.freqHz)
                        val x = fToX(pt.freqHz)
                        val y = dbToY(eqDb)
                        if (!started) {
                            path.moveTo(x, y)
                            started = true
                        } else {
                            path.lineTo(x, y)
                        }
                    }
                    if (started) {
                        drawPath(
                            path = path,
                            color = EqMeasGreen.copy(alpha = 0.85f),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                // 6. Digital Ceiling dashed line (respects visibility.ceiling)
                if (visibility.ceiling) {
                    val hy = dbToY(headroom.ceilingDb)
                    if (hy in -2f..(h + 2f)) {
                        drawLine(
                            color = EqCeilingAmber.copy(alpha = 0.85f),
                            start = Offset(leftInset, hy),
                            end = Offset(w - rightInset, hy),
                            strokeWidth = 2.dp.toPx(),
                            pathEffect = dashEffect
                        )
                    }
                }

                // 7. Main EQ Curve & Band Nodes
                if (visibility.eq) {
                    val eqPath = Path()
                    val step = 4f
                    val endX = w - rightInset
                    var x = leftInset
                    var started = false
                    while (x <= endX + step) {
                        val clampedX = x.coerceAtMost(endX)
                        val freq = xToF(clampedX)
                        val totalDb = BiquadMath.combinedResponseDb(cachedCoeffs, freq)
                        val y = dbToY(totalDb)
                        if (!started) {
                            eqPath.moveTo(clampedX, y)
                            started = true
                        } else {
                            eqPath.lineTo(clampedX, y)
                        }
                        if (clampedX >= endX) break
                        x += step
                    }

                    drawPath(
                        path = eqPath,
                        color = curveColor,
                        style = Stroke(width = 2.2.dp.toPx())
                    )

                    val activeRadius = 6.dp.toPx()
                    val inactiveRadius = 5.dp.toPx()
                    for (i in filters.indices) {
                        val band = filters[i]
                        val cx = fToX(band.freq)
                        val cy = dbToY(band.gain)
                        val isActive = i == activeBandIndex
                        val fillColor = when {
                            isActive -> curveColor
                            band.enabled -> Color(0xFF4A5263)
                            else -> Color(0xFF2B303B)
                        }
                        val strokeColor = when {
                            isActive -> Color.White
                            band.enabled -> Color(0xFF9AA3B5)
                            else -> Color(0xFF565E70)
                        }
                        val radius = if (isActive) activeRadius else inactiveRadius
                        drawCircle(
                            color = fillColor,
                            radius = radius,
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = strokeColor,
                            radius = radius,
                            center = Offset(cx, cy),
                            style = Stroke(width = if (isActive) 2.dp.toPx() else 1.2.dp.toPx())
                        )
                    }
                }
            }
        }

        // Interactive Legend Row
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LegendItem(
                label = "EQ Curve",
                color = curveColor,
                isVisible = visibility.eq,
                isDashed = false,
                onClick = { onToggleLegend("eq") }
            )
            LegendItem(
                label = "Digital Ceiling",
                color = EqCeilingAmber,
                isVisible = visibility.ceiling,
                isDashed = true,
                onClick = { onToggleLegend("ceiling") }
            )
            if (targetCurve != null) {
                LegendItem(
                    label = "Target Curve",
                    color = gridBaseColor.copy(alpha = 0.6f),
                    isVisible = visibility.target,
                    isDashed = true,
                    onClick = { onToggleLegend("target") }
                )
            }
            if (measurementCurve != null) {
                LegendItem(
                    label = "Raw Measurement",
                    color = EqRawOrange,
                    isVisible = visibility.raw,
                    isDashed = false,
                    onClick = { onToggleLegend("raw") }
                )
                LegendItem(
                    label = "EQ'd Measurement",
                    color = EqMeasGreen,
                    isVisible = visibility.eqMeas,
                    isDashed = false,
                    onClick = { onToggleLegend("eq_meas") }
                )
            }
        }
    }
}

@Composable
private fun LegendItem(
    label: String,
    color: Color,
    isVisible: Boolean,
    isDashed: Boolean,
    onClick: () -> Unit
) {
    val drawColor = if (isVisible) color else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val textColor = if (isVisible) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(
            modifier = Modifier
                .width(18.dp)
                .height(4.dp)
        ) {
            drawLine(
                color = drawColor,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 2.dp.toPx(),
                pathEffect = if (isDashed) PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f) else null
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor
        )
    }
}

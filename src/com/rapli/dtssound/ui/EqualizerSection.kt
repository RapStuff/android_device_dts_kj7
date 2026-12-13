/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.rapli.dtssound.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rapli.dtssound.R
import com.rapli.dtssound.backend.DtsEqPreset
import com.rapli.dtssound.ui.components.DtsSlider
import com.rapli.dtssound.ui.components.ExpressiveList
import com.rapli.dtssound.ui.components.ExpressiveListItem
import kotlin.math.roundToInt

private data class EqBandSpec(
    val freq: String,
    val axisLabel: String,
    val roleRes: Int,
    val descRes: Int,
)

private val BAND_SPECS = listOf(
    EqBandSpec("60 Hz", "60", R.string.dts_eq_band_60_role, R.string.dts_eq_band_60_desc),
    EqBandSpec("230 Hz", "230", R.string.dts_eq_band_230_role, R.string.dts_eq_band_230_desc),
    EqBandSpec("910 Hz", "910", R.string.dts_eq_band_910_role, R.string.dts_eq_band_910_desc),
    EqBandSpec("3.6 kHz", "3.6k", R.string.dts_eq_band_3k6_role, R.string.dts_eq_band_3k6_desc),
    EqBandSpec("14 kHz", "14k", R.string.dts_eq_band_14k_role, R.string.dts_eq_band_14k_desc),
)

@Composable
fun DtsEqualizerScreen(
    controlsEnabled: Boolean,
    geqEnabled: Boolean,
    bandsDb: List<Int>,
    activePreset: DtsEqPreset,
    bottomInnerPadding: Dp,
    onToggleGeq: (Boolean) -> Unit,
    onSelectPreset: (DtsEqPreset) -> Unit,
    onChangeBand: (Int, Int) -> Unit,
    onResetEq: () -> Unit,
    onQuickSavePreset: () -> Unit,
    onScrollabilityChanged: (Boolean, Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val listScrollState = rememberScrollState()
    val minOverflowPx = with(LocalDensity.current) { 48.dp.roundToPx() }
    val canScroll by remember(listScrollState, minOverflowPx) {
        derivedStateOf { listScrollState.maxValue > minOverflowPx }
    }
    val isAtTop by remember(listScrollState) {
        derivedStateOf { listScrollState.value == 0 }
    }
    LaunchedEffect(canScroll, isAtTop) {
        onScrollabilityChanged(canScroll, isAtTop)
    }
    val curveColor by animateColorAsState(
        targetValue = if (controlsEnabled && geqEnabled) cs.primary else cs.outlineVariant,
        label = "eqCurveColor",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(listScrollState)
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = bottomInnerPadding + 24.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ExpressiveList(
            content = listOf {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Equalizer,
                                contentDescription = null,
                                tint = if (controlsEnabled && geqEnabled) cs.primary else cs.onSurfaceVariant,
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.dts_geq_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.dts_geq_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = geqEnabled,
                            onCheckedChange = onToggleGeq,
                            enabled = controlsEnabled,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.height(104.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("+12", style = MaterialTheme.typography.labelSmall, color = cs.outline)
                            Text("0 dB", style = MaterialTheme.typography.labelSmall, color = cs.outline)
                            Text("-12", style = MaterialTheme.typography.labelSmall, color = cs.outline)
                        }
                        EqResponseCurve(
                            bandsDb = bandsDb,
                            lineColor = curveColor,
                            modifier = Modifier
                                .weight(1f)
                                .height(104.dp),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 34.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        BAND_SPECS.forEach { spec ->
                            Text(
                                text = spec.axisLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onQuickSavePreset) {
                            Text(stringResource(R.string.dts_save_preset))
                        }
                        FilledTonalButton(
                            onClick = onResetEq,
                            enabled = controlsEnabled && bandsDb.any { it != 0 },
                        ) {
                            Text(stringResource(R.string.dts_eq_reset))
                        }
                    }
                }
            },
        )

        val presets = listOf(
            DtsEqPreset.FLAT to stringResource(R.string.dts_eq_flat),
            DtsEqPreset.VOCAL to stringResource(R.string.dts_eq_vocal),
            DtsEqPreset.BASS to stringResource(R.string.dts_eq_bass),
            DtsEqPreset.CLEAR to stringResource(R.string.dts_eq_clear),
        )
        val activePresetDesc = when (activePreset) {
            DtsEqPreset.FLAT -> stringResource(R.string.dts_eq_flat_desc)
            DtsEqPreset.VOCAL -> stringResource(R.string.dts_eq_vocal_desc)
            DtsEqPreset.BASS -> stringResource(R.string.dts_eq_bass_desc)
            DtsEqPreset.CLEAR -> stringResource(R.string.dts_eq_clear_desc)
            DtsEqPreset.CUSTOM -> stringResource(R.string.dts_eq_custom_desc)
        }

        ExpressiveList(
            title = stringResource(R.string.dts_eq_presets_section),
            content = listOf {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    ) {
                        presets.forEachIndexed { idx, (preset, label) ->
                            val shapes = when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                presets.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            }
                            ToggleButton(
                                checked = geqEnabled && activePreset == preset,
                                onCheckedChange = { onSelectPreset(preset) },
                                enabled = controlsEnabled,
                                shapes = shapes,
                                colors = ToggleButtonDefaults.tonalToggleButtonColors(),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                    Text(
                        text = activePresetDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            },
        )

        ExpressiveList(
            title = stringResource(R.string.dts_eq_bands_section),
            content = BAND_SPECS.mapIndexed { index, spec ->
                {
                    val db = bandsDb.getOrElse(index) { 0 }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${spec.freq} · ${stringResource(spec.roleRes)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                )
                            }
                            Text(
                                text = if (db > 0) "+${db} dB" else "$db dB",
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = if (controlsEnabled && geqEnabled) cs.primary else cs.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = stringResource(spec.descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                        DtsSlider(
                            value = db.toFloat(),
                            onValueChange = { value ->
                                val snapped = value.roundToInt().coerceIn(-12, 12)
                                if (snapped != db) onChangeBand(index, snapped)
                            },
                            valueRange = -12f..12f,
                            steps = 23,
                            enabled = controlsEnabled && geqEnabled,
                        )
                    }
                }
            },
        )

        ExpressiveList(
            title = stringResource(R.string.dts_eq_guide_section),
            content = listOf(
                {
                    ExpressiveListItem(
                        leadingContent = {
                            Icon(Icons.Filled.Tune, contentDescription = null, tint = cs.primary)
                        },
                        headlineContent = { Text(stringResource(R.string.dts_eq_guide_native_title)) },
                        supportingContent = { Text(stringResource(R.string.dts_eq_guide_native_desc)) },
                    )
                },
                {
                    ExpressiveListItem(
                        leadingContent = {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = cs.primary)
                        },
                        headlineContent = { Text(stringResource(R.string.dts_eq_guide_headroom_title)) },
                        supportingContent = { Text(stringResource(R.string.dts_eq_guide_headroom_desc)) },
                    )
                },
            ),
        )
    }
}

@Composable
private fun EqResponseCurve(
    bandsDb: List<Int>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val padY = 10.dp.toPx()
        val usableH = (h - padY * 2f).coerceAtLeast(1f)
        val centerY = padY + usableH / 2f

        drawLine(
            color = gridColor,
            start = Offset(0f, centerY),
            end = Offset(w, centerY),
            strokeWidth = 1.dp.toPx(),
        )

        if (bandsDb.size != 5) return@Canvas
        val stepX = w / 4f
        val points = bandsDb.mapIndexed { idx, db ->
            val norm = (db.coerceIn(-12, 12) + 12f) / 24f
            Offset(
                x = idx * stepX,
                y = padY + (1f - norm) * usableH,
            )
        }

        val strokePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 0 until points.lastIndex) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val midX = (p0.x + p1.x) / 2f
                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
            }
        }

        val fillPath = Path().apply {
            addPath(strokePath)
            lineTo(points.last().x, h)
            lineTo(points.first().x, h)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = 0.24f),
                    lineColor.copy(alpha = 0.0f),
                ),
            ),
        )
        drawPath(
            path = strokePath,
            color = lineColor,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
        )
        points.forEach { pt ->
            drawCircle(
                color = lineColor,
                radius = 4.dp.toPx(),
                center = pt,
            )
        }
    }
}

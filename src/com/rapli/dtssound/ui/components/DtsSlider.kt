/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlin.math.abs

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DtsSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    isPending: Boolean = false,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val state = remember(steps, valueRange) {
        SliderState(
            value = value,
            steps = steps,
            onValueChangeFinished = { latestOnFinished?.invoke() },
            valueRange = valueRange,
        )
    }
    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    var interactionVersion by remember { mutableIntStateOf(0) }
    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    state.onValueChange = { newVal ->
        state.value = newVal
        interactionVersion++
        latestOnValueChange(newVal)
    }

    LaunchedEffect(value, isDragged, isPending, enabled, state, interactionVersion) {
        val target = value.coerceIn(valueRange.start, valueRange.endInclusive)
        if (!enabled) {
            state.value = target
            return@LaunchedEffect
        }
        if (isDragged || isPending) return@LaunchedEffect
        if (abs(state.value - target) < 0.001f) {
            state.value = target
            return@LaunchedEffect
        }
        state.shouldAutoSnap = false
        try {
            animate(state.value, target, animationSpec = spatialSpec) { position, _ ->
                state.value = position.coerceIn(valueRange.start, valueRange.endInclusive)
            }
            state.value = target
        } finally {
            state.shouldAutoSnap = true
        }
    }

    Slider(
        state = state,
        modifier = modifier,
        enabled = enabled,
        interactionSource = interactionSource,
    )
}

/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.ui.components

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.widget.ImageView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawText
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.rapli.dtssound.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface DecodedHeaderMedia {
    data class Animated(val drawable: Drawable) : DecodedHeaderMedia
    data class Static(val bitmap: ImageBitmap) : DecodedHeaderMedia
}

@Composable
fun DtsHeaderBanner(
    customHeaderUri: String?,
    isEngineActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mediaState = produceState<DecodedHeaderMedia?>(initialValue = null, key1 = customHeaderUri) {
        value = if (customHeaderUri.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val uri = Uri.parse(customHeaderUri)
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    val drawable = ImageDecoder.decodeDrawable(source)
                    if (drawable is AnimatedImageDrawable) {
                        drawable.start()
                        DecodedHeaderMedia.Animated(drawable)
                    } else {
                        DecodedHeaderMedia.Static(ImageDecoder.decodeBitmap(source).asImageBitmap())
                    }
                }.getOrNull()
            }
        }
    }

    Box(modifier = modifier) {
        when (val media = mediaState.value) {
            is DecodedHeaderMedia.Animated -> {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            setImageDrawable(media.drawable)
                            (media.drawable as? AnimatedImageDrawable)?.start()
                        }
                    },
                    update = { view ->
                        view.setImageDrawable(media.drawable)
                        (media.drawable as? AnimatedImageDrawable)?.start()
                    },
                )
            }
            is DecodedHeaderMedia.Static -> {
                Image(
                    bitmap = media.bitmap,
                    contentDescription = "DTS Sound Header",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            null -> {
                DtsDefaultBanner(
                    isEngineActive = isEngineActive,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Persistent bottom scrim so DTS:X stays legible over any custom banner or GIF.
        // Tinted to the active theme: white fade on light surfaces, black fade on dark.
        val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        val scrimColor = if (isDarkTheme) Color.Black.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.90f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, scrimColor),
                    ),
                ),
        )

        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DtsXBadge(
                outlineColor = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

@Composable
private fun DtsXBadge(
    outlineColor: Color,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val strokePx = with(density) { 2.dp.toPx() }
    val textStyle = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Black,
        letterSpacing = 0.5.sp,
    )
    val badgeLabel = stringResource(R.string.dts_badge_label)
    val textLayout = remember(textMeasurer, textStyle, badgeLabel) {
        textMeasurer.measure(badgeLabel, textStyle.copy(color = Color.White))
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Canvas(
            modifier = Modifier.size(
                width = with(density) { (textLayout.size.width + strokePx * 2f).toDp() },
                height = with(density) { (textLayout.size.height + strokePx * 2f).toDp() },
            ),
        ) {
            // Fake outline: stamp the glyph fill around the perimeter in the Material You
            // outline color, then draw the white fill on top.
            val base = Offset(strokePx, strokePx)
            val offsets = listOf(
                Offset(strokePx, 0f), Offset(-strokePx, 0f), Offset(0f, strokePx), Offset(0f, -strokePx),
                Offset(strokePx * 0.7f, strokePx * 0.7f), Offset(-strokePx * 0.7f, strokePx * 0.7f),
                Offset(strokePx * 0.7f, -strokePx * 0.7f), Offset(-strokePx * 0.7f, -strokePx * 0.7f),
            )
            offsets.forEach { off ->
                drawText(textLayout, color = outlineColor, topLeft = base + off)
            }
            drawText(textLayout, color = Color.White, topLeft = base)
        }
    }
}

@Composable
private fun DtsDefaultBanner(
    isEngineActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val startBg = cs.primaryContainer
    val midBg = cs.secondaryContainer
    val endBg = cs.tertiaryContainer
    val accent = cs.primary
    val onAccent = cs.onPrimaryContainer

    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(startBg, midBg, endBg),
                start = Offset.Zero,
                end = Offset(900f, 600f),
            ),
        ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.68f
            val cy = h * 0.44f

            listOf(0.22f, 0.36f, 0.52f).forEachIndexed { idx, factor ->
                drawCircle(
                    color = accent.copy(alpha = 0.14f - idx * 0.03f),
                    radius = h * factor,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.6.dp.toPx()),
                )
            }

            val wavePath = Path().apply {
                moveTo(0f, h * 0.66f)
                cubicTo(w * 0.25f, h * 0.40f, w * 0.55f, h * 0.86f, w, h * 0.48f)
            }
            drawPath(
                path = wavePath,
                color = accent.copy(alpha = if (isEngineActive) 0.36f else 0.20f),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
            )

            val wavePathSecondary = Path().apply {
                moveTo(0f, h * 0.76f)
                cubicTo(w * 0.30f, h * 0.90f, w * 0.62f, h * 0.36f, w, h * 0.64f)
            }
            drawPath(
                path = wavePathSecondary,
                color = onAccent.copy(alpha = 0.16f),
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
            )

            val barWidths = 4.5.dp.toPx()
            val barSpacing = 8.dp.toPx()
            val barHeights = listOf(0.16f, 0.28f, 0.40f, 0.28f, 0.16f)
            val totalWidth = barHeights.size * barWidths + (barHeights.size - 1) * (barSpacing - barWidths)
            val startX = cx - totalWidth / 2f
            barHeights.forEachIndexed { i, ratio ->
                val bh = h * ratio
                val bx = startX + i * barSpacing
                val by = cy - bh / 2f
                drawRoundRect(
                    color = onAccent.copy(alpha = if (i == 2) 0.90f else 0.62f),
                    topLeft = Offset(bx, by),
                    size = Size(barWidths, bh),
                    cornerRadius = CornerRadius(barWidths / 2f, barWidths / 2f),
                )
            }
        }
    }
}

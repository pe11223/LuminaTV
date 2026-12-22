package com.lumina.tv.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

object LuminaColors {
    val Bg = Color(0xFF0B0E14)
    val Surface = Color(0xFF131926)
    val SurfaceElevated = Color(0xFF1B2335)
    val SurfaceBorder = Color(0xFF273248)
    val Accent = Color(0xFF38BDF8)
    val AccentSoft = Color(0x3338BDF8)
    val AccentOn = Color(0xFF061320)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
    val Overlay = Color(0xCC0B0E14)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LuminaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = LuminaColors.Accent,
            onPrimary = LuminaColors.AccentOn,
            background = LuminaColors.Bg,
            onBackground = LuminaColors.TextPrimary,
            surface = LuminaColors.Surface,
            onSurface = LuminaColors.TextPrimary,
            surfaceVariant = LuminaColors.SurfaceElevated,
            onSurfaceVariant = LuminaColors.TextSecondary,
            border = LuminaColors.SurfaceBorder
        ),
        content = content
    )
}

fun Modifier.tvFocusHighlight(
    focused: Boolean,
    shape: Shape = RoundedCornerShape(12.dp),
    scale: Float = 1.045f,
    borderWidth: Dp = 2.5.dp,
    borderColor: Color = LuminaColors.Accent
): Modifier = composed {
    val animScale by animateFloatAsState(
        targetValue = if (focused) scale else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "tvScale"
    )
    this
        .graphicsLayer {
            scaleX = animScale
            scaleY = animScale
        }
        .clip(shape)
        .border(
            width = if (focused) borderWidth else 1.dp,
            color = if (focused) borderColor else Color(0x22FFFFFF),
            shape = shape
        )
}

package com.lumina.tv.ui.theme

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

object LuminaColors {
    val Bg = Color(0xFF080B12)
    val Surface = Color(0xFF111826)
    val SurfaceElevated = Color(0xFF1A2538)
    val SurfaceBorder = Color(0xFF283650)
    val Accent = Color(0xFF38BDF8)
    val AccentSoft = Color(0x3338BDF8)
    val AccentOn = Color(0xFF041320)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFA0AEC0)
    val TextMuted = Color(0xFF6B7C93)
    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
    val Overlay = Color(0xCC070A10)
}

enum class GlassTone { SUBTLE, PANEL, MODAL, PILL, PRIMARY }

object LuminaGlass {
    val SubtleFill = Brush.verticalGradient(
        listOf(Color(0x9E1E2C42), Color(0x7A101828))
    )
    val PanelFill = Brush.verticalGradient(
        listOf(Color(0xBE1B273C), Color(0xA60E1523))
    )
    val ModalFill = Brush.verticalGradient(
        listOf(Color(0xE8182438), Color(0xDF0C1320))
    )
    val PillFill = Brush.verticalGradient(
        listOf(Color(0xCC172438), Color(0xB80B121E))
    )
    val PrimaryFill = Brush.verticalGradient(
        listOf(Color(0xE638BDF8), Color(0xD90284C7))
    )
    val PrimaryFocusedFill = Brush.verticalGradient(
        listOf(Color(0xFA7DD3FC), Color(0xEB0EA5E9))
    )
    val TopSheen = Brush.verticalGradient(
        0f to Color(0x30FFFFFF),
        0.34f to Color(0x0EFFFFFF),
        0.56f to Color.Transparent,
        1f to Color.Transparent
    )
    val TopSheenSubtle = Brush.verticalGradient(
        0f to Color(0x20FFFFFF),
        0.32f to Color(0x08FFFFFF),
        0.52f to Color.Transparent,
        1f to Color.Transparent
    )
    val RimUnfocused = Brush.linearGradient(
        listOf(
            Color(0x62FFFFFF),
            Color(0x2A7DD3FC),
            Color(0x14FFFFFF),
            Color(0x3038BDF8)
        )
    )
    val RimFocused = Brush.linearGradient(
        listOf(
            Color(0xFFFFFFFF),
            Color(0xFF7DD3FC),
            Color(0xFF38BDF8),
            Color(0xD6FFFFFF)
        )
    )
    val RimPrimary = Brush.linearGradient(
        listOf(
            Color(0xAAFFFFFF),
            Color(0x48BAE6FD),
            Color(0x240284C7),
            Color(0x70E0F2FE)
        )
    )
    val RimSoftCard = Brush.linearGradient(
        listOf(
            Color(0x3CFFFFFF),
            Color(0x187DD3FC),
            Color(0x0CFFFFFF),
            Color(0x1AFFFFFF)
        )
    )
}

val LocalLiquidGlassBlurEnabled = staticCompositionLocalOf { true }

fun supportsRealtimeGlassBlur(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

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

/**
 * Zero-cost layered ambient aurora background for TV screens so translucent
 * Liquid Glass cards and capsules visibly catch subtle cyan/indigo depth.
 */
fun Modifier.luminaAmbientBackdrop(
    baseColor: Color = LuminaColors.Bg
): Modifier = this
    .background(baseColor)
    .drawWithCache {
        val topLeftGlow = Brush.radialGradient(
            colors = listOf(Color(0x2A0EA5E9), Color(0x0E0284C7), Color.Transparent),
            center = Offset(size.width * 0.14f, size.height * 0.08f),
            radius = size.maxDimension * 0.58f
        )
        val topRightGlow = Brush.radialGradient(
            colors = listOf(Color(0x226366F1), Color(0x0A3B82F6), Color.Transparent),
            center = Offset(size.width * 0.88f, size.height * 0.12f),
            radius = size.maxDimension * 0.52f
        )
        val bottomGlow = Brush.radialGradient(
            colors = listOf(Color(0x180891B2), Color.Transparent),
            center = Offset(size.width * 0.52f, size.height * 1.05f),
            radius = size.maxDimension * 0.62f
        )
        onDrawBehind {
            drawRect(brush = topLeftGlow)
            drawRect(brush = topRightGlow)
            drawRect(brush = bottomGlow)
        }
    }

/**
 * Adaptive Liquid Glass surface: translucent sapphire fill, top inner specular sheen,
 * and diagonal refractive gradient rim. Zero realtime blur cost on Android 8–11.
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(18.dp),
    tone: GlassTone = GlassTone.PANEL,
    focused: Boolean = false,
    borderWidth: Dp = if (focused) 2.dp else 1.dp
): Modifier {
    val fillBrush = when {
        tone == GlassTone.PRIMARY && focused -> LuminaGlass.PrimaryFocusedFill
        tone == GlassTone.PRIMARY -> LuminaGlass.PrimaryFill
        tone == GlassTone.SUBTLE -> LuminaGlass.SubtleFill
        tone == GlassTone.MODAL -> LuminaGlass.ModalFill
        tone == GlassTone.PILL -> LuminaGlass.PillFill
        else -> LuminaGlass.PanelFill
    }
    val sheenBrush = if (tone == GlassTone.SUBTLE) LuminaGlass.TopSheenSubtle else LuminaGlass.TopSheen
    val rimBrush = when {
        focused -> LuminaGlass.RimFocused
        tone == GlassTone.PRIMARY -> LuminaGlass.RimPrimary
        else -> LuminaGlass.RimUnfocused
    }
    return this
        .clip(shape)
        .background(fillBrush, shape)
        .drawWithContent {
            drawRect(brush = sheenBrush)
            if (focused && tone != GlassTone.PRIMARY) {
                drawRect(color = Color(0x20FFFFFF))
            }
            drawContent()
        }
        .border(width = borderWidth, brush = rimBrush, shape = shape)
}

/**
 * Hardware-accelerated RenderEffect backdrop blur ONLY for background layers
 * on Android 12+ (API 31+). Complete no-op on Android 8–11 and when disabled.
 */
fun Modifier.ambientBackdropBlur(
    enabled: Boolean,
    radius: Dp = 16.dp
): Modifier = composed {
    if (enabled && supportsRealtimeGlassBlur() && LocalLiquidGlassBlurEnabled.current) {
        this.blur(radius)
    } else {
        this
    }
}

fun Modifier.tvFocusHighlight(
    focused: Boolean,
    shape: Shape = RoundedCornerShape(12.dp),
    scale: Float = 1.045f,
    borderWidth: Dp = 2.5.dp,
    borderColor: Color? = null
): Modifier = composed {
    val animScale by animateFloatAsState(
        targetValue = if (focused) scale else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "tvScale"
    )
    val base = this
        .graphicsLayer {
            scaleX = animScale
            scaleY = animScale
        }
        .clip(shape)

    if (borderColor != null && focused) {
        base.border(width = borderWidth, color = borderColor, shape = shape)
    } else {
        base.border(
            width = if (focused) borderWidth else 1.dp,
            brush = if (focused) LuminaGlass.RimFocused else LuminaGlass.RimSoftCard,
            shape = shape
        )
    }
}

package com.lumina.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.lumina.tv.ui.theme.GlassTone
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.liquidGlass

enum class TvKeyboardMode { URL, TEXT, SEARCH }

private val KbCardShape = RoundedCornerShape(18.dp)
private val KbKeyShape = RoundedCornerShape(8.dp)
private val KbChipShape = RoundedCornerShape(9.dp)

private val DIGIT_ROW = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
private val ALPHA_ROW_1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
private val ALPHA_ROW_2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", ".")
private val ALPHA_ROW_3 = listOf("z", "x", "c", "v", "b", "n", "m", "/", ":", "-")

private val SYMBOL_ROW_1 = listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")")
private val SYMBOL_ROW_2 = listOf("-", "_", "=", "+", "/", ":", ";", "?", ",", ".")
private val SYMBOL_ROW_3 = listOf("~", "[", "]", "{", "}", "<", ">", "|", "\\", "'")

private val URL_QUICK_CHIPS = listOf("http://", "https://", "192.168.", ":8096", ".com", "/emby")
private val TEXT_QUICK_CHIPS = listOf("admin", "@", ".", "_", "-")

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvOnScreenKeyboard(
    mode: TvKeyboardMode,
    onInsert: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "",
    currentValue: String = "",
    masked: Boolean = false,
    actionLabel: String = "确定",
    firstKeyFocus: FocusRequester? = null
) {
    val compact = mode == TvKeyboardMode.SEARCH
    val keyHeight = if (compact) 31.dp else 36.dp
    val rowGap = if (compact) 5.dp else 6.dp
    val keyGap = if (compact) 5.dp else 5.dp

    var shifted by remember { mutableStateOf(false) }
    var symbolMode by remember { mutableStateOf(false) }

    val row1 = if (symbolMode) SYMBOL_ROW_1 else ALPHA_ROW_1.map { if (shifted) it.uppercase() else it }
    val row2 = if (symbolMode) SYMBOL_ROW_2 else ALPHA_ROW_2.map { if (shifted) it.uppercase() else it }
    val row3 = if (symbolMode) SYMBOL_ROW_3 else ALPHA_ROW_3.map { if (shifted) it.uppercase() else it }

    val quickChips = when (mode) {
        TvKeyboardMode.URL -> URL_QUICK_CHIPS
        TvKeyboardMode.TEXT -> TEXT_QUICK_CHIPS
        TvKeyboardMode.SEARCH -> emptyList()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(shape = KbCardShape, tone = GlassTone.PANEL)
            .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 10.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(rowGap)
    ) {
        // Optional header preview for SetupScreen (SearchScreen already shows OutlinedTextField above)
        if (!compact && title.isNotBlank()) {
            val previewText = when {
                currentValue.isEmpty() -> "未输入"
                masked -> "•".repeat(currentValue.length)
                else -> currentValue
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = title,
                    color = LuminaColors.Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(KbChipShape)
                        .background(Color(0xFF0B0E14))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = previewText,
                        color = if (currentValue.isEmpty()) LuminaColors.TextMuted else LuminaColors.TextPrimary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Quick shortcut chips for URL / account entry
        if (quickChips.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickChips.forEach { chip ->
                    KbKeyButton(
                        label = chip,
                        height = 28.dp,
                        accent = false,
                        fontSizeSp = 11,
                        modifier = Modifier.weight(1f),
                        onClick = { onInsert(chip) }
                    )
                }
            }
        }

        // Digits row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(keyGap)
        ) {
            DIGIT_ROW.forEachIndexed { idx, key ->
                val isFirst = compact && idx == 0
                KbKeyButton(
                    label = key,
                    height = keyHeight,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (isFirst && firstKeyFocus != null) Modifier.focusRequester(firstKeyFocus) else Modifier),
                    onClick = { onInsert(key) }
                )
            }
        }

        // Alpha / Symbol row 1
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(keyGap)
        ) {
            row1.forEachIndexed { idx, key ->
                val isFirst = !compact && idx == 0
                KbKeyButton(
                    label = key,
                    height = keyHeight,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (isFirst && firstKeyFocus != null) Modifier.focusRequester(firstKeyFocus) else Modifier),
                    onClick = { onInsert(key) }
                )
            }
        }

        // Alpha / Symbol row 2
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(keyGap)
        ) {
            row2.forEach { key ->
                KbKeyButton(
                    label = key,
                    height = keyHeight,
                    modifier = Modifier.weight(1f),
                    onClick = { onInsert(key) }
                )
            }
        }

        // Alpha / Symbol row 3
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(keyGap)
        ) {
            row3.forEach { key ->
                KbKeyButton(
                    label = key,
                    height = keyHeight,
                    modifier = Modifier.weight(1f),
                    onClick = { onInsert(key) }
                )
            }
        }

        // Bottom control row
        Spacer(Modifier.height(1.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (compact) {
                KbKeyButton(
                    label = "空格",
                    height = keyHeight,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(1.4f),
                    onClick = { onInsert(" ") }
                )
                KbKeyButton(
                    label = "退格",
                    height = keyHeight,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(1f),
                    onClick = onBackspace
                )
                KbKeyButton(
                    label = "清空",
                    height = keyHeight,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(1f),
                    onClick = onClear
                )
                KbKeyButton(
                    label = actionLabel,
                    height = keyHeight,
                    accent = true,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(1.2f),
                    onClick = onAction
                )
                KbKeyButton(
                    label = "收起",
                    height = keyHeight,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss
                )
            } else {
                KbKeyButton(
                    label = if (shifted) "大写" else "小写",
                    height = keyHeight,
                    selected = shifted && !symbolMode,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        symbolMode = false
                        shifted = !shifted
                    }
                )
                KbKeyButton(
                    label = if (symbolMode) "字母" else "符号",
                    height = keyHeight,
                    selected = symbolMode,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(1f),
                    onClick = { symbolMode = !symbolMode }
                )
                KbKeyButton(
                    label = "退格",
                    height = keyHeight,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(1f),
                    onClick = onBackspace
                )
                KbKeyButton(
                    label = "清空",
                    height = keyHeight,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(0.95f),
                    onClick = onClear
                )
                KbKeyButton(
                    label = actionLabel,
                    height = keyHeight,
                    accent = true,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(1.15f),
                    onClick = onAction
                )
                KbKeyButton(
                    label = "收起",
                    height = keyHeight,
                    fontSizeSp = 12,
                    modifier = Modifier.weight(0.9f),
                    onClick = onDismiss
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun KbKeyButton(
    label: String,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    selected: Boolean = false,
    fontSizeSp: Int = 13
) {
    var focused by remember { mutableStateOf(false) }
    val animScale by animateFloatAsState(
        targetValue = if (focused) 1.07f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "kbKeyScale"
    )
    val fg = when {
        accent -> LuminaColors.AccentOn
        selected -> LuminaColors.Accent
        else -> LuminaColors.TextPrimary
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = animScale
                scaleY = animScale
            }
            .liquidGlass(
                shape = KbKeyShape,
                tone = when {
                    accent -> GlassTone.PRIMARY
                    selected -> GlassTone.PANEL
                    else -> GlassTone.SUBTLE
                },
                focused = focused || selected,
                borderWidth = if (focused) 2.dp else 0.75.dp
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = fontSizeSp.sp,
            fontWeight = if (accent || focused || selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

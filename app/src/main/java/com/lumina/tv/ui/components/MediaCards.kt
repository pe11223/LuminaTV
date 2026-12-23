package com.lumina.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.ui.theme.GlassTone
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.LuminaGlass
import com.lumina.tv.ui.theme.liquidGlass
import com.lumina.tv.ui.theme.tvFocusHighlight

private val CardShape12 = RoundedCornerShape(12.dp)
private val ButtonShape12 = RoundedCornerShape(12.dp)
private val BadgeShape8 = RoundedCornerShape(8.dp)
private val MiniGlassBadgeShape = RoundedCornerShape(7.dp)
private val ContinueCardScrim = Brush.verticalGradient(
    0f to Color.Transparent,
    0.55f to Color.Transparent,
    1f to Color(0xCC06090F)
)
private val LibraryCardScrim = Brush.verticalGradient(
    0f to Color(0x440B0E14),
    1f to Color(0xCC06090F)
)
private val PosterCardScrim = Brush.verticalGradient(
    0f to Color.Transparent,
    0.7f to Color.Transparent,
    1f to Color(0x6606090F)
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SpecBadge(text: String, accent: Boolean = false, onVideo: Boolean = false) {
    val bg = when {
        onVideo && accent -> Color(0xCE0B2338)
        onVideo -> Color(0xAA080D16)
        accent -> Color(0x3638BDF8)
        else -> Color(0x28E2E8F0)
    }
    val rim = if (accent) LuminaGlass.RimPrimary else LuminaGlass.RimUnfocused
    Box(
        modifier = Modifier
            .clip(BadgeShape8)
            .background(bg)
            .border(0.75.dp, rim, BadgeShape8)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = if (accent) LuminaColors.Accent else LuminaColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ContinueCard(
    item: EmbyItem,
    serverUrl: String,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    serverType: String = "emby"
) {
    var focused by remember { mutableStateOf(false) }
    val backdropTarget = item.primaryBackdropTarget
    val imgUrl = remember(item.id, serverUrl, serverType) {
        if (backdropTarget != null) {
            EmbyApiClient.buildImageUrl(serverUrl, backdropTarget.first, backdropTarget.second, "Backdrop", 480, serverType)
        } else {
            EmbyApiClient.buildImageUrl(serverUrl, item.id, item.imageTags["Primary"], "Primary", 480, serverType)
        }
    }

    Column(modifier = modifier.width(236.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .tvFocusHighlight(focused, CardShape12)
                .background(LuminaColors.Surface)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
                .clickable(onClick = onClick)
        ) {
            AsyncImage(
                model = imgUrl,
                contentDescription = item.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ContinueCardScrim)
            )
            item.episodeBadge?.let { badge ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .liquidGlass(shape = MiniGlassBadgeShape, tone = GlassTone.PILL, borderWidth = 0.75.dp)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(badge, color = LuminaColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (item.progressFraction > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .background(Color(0x44FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.progressFraction)
                            .height(3.5.dp)
                            .background(LuminaColors.Accent)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.displayTitle,
            color = if (focused) LuminaColors.TextPrimary else Color(0xFFE2E8F0),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        item.displaySubtitle?.let { sub ->
            Text(
                text = sub,
                color = LuminaColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LibraryCard(
    item: EmbyItem,
    serverUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    serverType: String = "emby"
) {
    var focused by remember { mutableStateOf(false) }
    val imgUrl = remember(item.id, serverUrl, serverType) {
        EmbyApiClient.buildImageUrl(serverUrl, item.id, item.imageTags["Primary"], "Primary", 420, serverType)
    }

    Box(
        modifier = modifier
            .width(196.dp)
            .aspectRatio(16f / 9f)
            .tvFocusHighlight(focused, CardShape12)
            .background(LuminaColors.Surface)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = imgUrl,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LibraryCardScrim)
        )
        Text(
            text = item.name,
            color = LuminaColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PosterCard(
    item: EmbyItem,
    serverUrl: String,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    serverType: String = "emby",
    cardWidth: Dp = 142.dp
) {
    var focused by remember { mutableStateOf(false) }
    val imgUrl = remember(item.id, serverUrl, serverType) {
        val tag = item.imageTags["Primary"] ?: item.seriesPrimaryImageTag
        EmbyApiClient.buildImageUrl(serverUrl, item.id, tag, "Primary", 360, serverType)
    }

    Column(modifier = modifier.width(cardWidth)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .tvFocusHighlight(focused, CardShape12)
                .background(LuminaColors.Surface)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
                .clickable(onClick = onClick)
        ) {
            AsyncImage(
                model = imgUrl,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PosterCardScrim)
            )
            item.communityRating?.takeIf { it > 0 }?.let { rating ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .liquidGlass(shape = MiniGlassBadgeShape, tone = GlassTone.PILL, borderWidth = 0.75.dp)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "%.1f".format(rating),
                        color = LuminaColors.Warning,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.name,
            color = if (focused) LuminaColors.TextPrimary else Color(0xFFE2E8F0),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        item.productionYear?.let { year ->
            Text(text = year.toString(), color = LuminaColors.TextMuted, fontSize = 11.sp)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LuminaButton(
    text: String,
    primary: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val animScale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "btnScale"
    )
    val fg = if (primary) LuminaColors.AccentOn else LuminaColors.TextPrimary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = animScale
                scaleY = animScale
            }
            .liquidGlass(
                shape = ButtonShape12,
                tone = if (primary) GlassTone.PRIMARY else GlassTone.SUBTLE,
                focused = focused,
                borderWidth = if (focused) 2.dp else 1.dp
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 13.dp else 20.dp, vertical = if (compact) 8.dp else 10.dp)
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = if (compact) 13.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

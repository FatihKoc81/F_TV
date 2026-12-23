package com.iptvplayer.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val Background = Color(0xFF0A0A0A)
val SurfaceColor = Color(0xFF181818)
val Glass = Color.White.copy(alpha = 0.06f)
val GlassBorder = Color.White.copy(alpha = 0.10f)
val Accent1 = Color(0xFFE50914)   // sinema kırmızısı
val Accent2 = Color(0xFFB20710)
val AccentGradient = Brush.linearGradient(listOf(Accent1, Accent2))
val BackgroundGradient = Brush.verticalGradient(listOf(Color(0xFF141414), Background))
val Muted = Color(0xFFA3A3A3)
/** Menü düğmelerinin mavi çerçevesi. */
val MenuBlue = Color(0xFF3B82F6)

private val colors = darkColorScheme(
    primary = Accent1,
    onPrimary = Color.White,
    secondary = Accent2,
    background = Background,
    surface = SurfaceColor,
    surfaceVariant = Color(0xFF232323),
    onSurface = Color(0xFFE5E7EB),
)

private val typography = androidx.compose.material3.Typography().let { t ->
    t.copy(
        headlineLarge = t.headlineLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
        titleLarge = t.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-0.2).sp),
        titleMedium = t.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    )
}

@Composable
fun IptvTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}

/**
 * Hem dokunmatik hem kumanda (D-pad) ile kullanılabilen kart.
 * Odaklanınca büyür ve çerçevesi parlar; TV'de nerede olduğunuzu gösterir.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.tvCard(
    selected: Boolean = false,
    outline: Boolean = true,
    shape: Shape = RoundedCornerShape(16.dp),
    onLongClick: (() -> Unit)? = null,
    focusScale: Float = 1.08f,
    focusShadow: Dp = 20.dp,
    onClick: () -> Unit,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusScale else 1f, label = "scale")
    val borderColor = when {
        focused -> Color.White
        selected -> Color.White.copy(alpha = 0.35f)
        outline -> Color.White.copy(alpha = 0.07f)
        else -> Color.Transparent
    }
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .then(if (focused && focusShadow > 0.dp) Modifier.shadow(focusShadow, shape) else Modifier)
        .onFocusChanged { focused = it.isFocused }
        .border(if (focused) 3.dp else 1.dp, borderColor, shape)
        .clip(shape)
        .combinedClickable(onLongClick = onLongClick, onClick = onClick)
}


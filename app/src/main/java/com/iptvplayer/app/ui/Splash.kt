package com.iptvplayer.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Text
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

// Sinematik açılış (sahip 2026-12-14, referans görsel): siyah → ufukta mavi ışık → mavi/kırmızı enerji dalgaları →
// parçacıklardan metalik F → "F IPTV" → yükleme çubuğu (içerik hazır olunca %100) → ana ekrana geçiş.
// Tamamı Canvas + tek kare saati; ağır 3B yok, bellekte yalnız bir logo resmi.

private val ElecBlue = Color(0xFF1E90FF)
private val IceBlue = Color(0xFF7CC8FF)
private val Red = Color(0xFFFF2A3D)
private val Navy = Color(0xFF040A1C)

private class Particle(val sx: Float, val sy: Float, val tx: Float, val ty: Float, val red: Boolean, val delay: Float, val r: Float)
private class Star(val x: Float, val y: Float, val r: Float, val ph: Float)

private fun smooth(a: Float, b: Float, t: Float): Float {
    val x = ((t - a) / (b - a)).coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
}

/** [ready]: içerik yüklendi (ya da hata ile bitti). Animasyon ve yükleme ikisi de bitince [onDone] çağrılır. */
@Composable
fun SplashIntro(ready: Boolean, onDone: () -> Unit) {
    var t by remember { mutableFloatStateOf(0f) }
    var start by remember { mutableLongStateOf(0L) }
    val progress = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    val readyNow by androidx.compose.runtime.rememberUpdatedState(ready)

    // Kare saati (60 FPS): yalnız splash açıkken çalışır
    LaunchedEffect(Unit) {
        while (exit.value < 1f) withFrameNanos { n -> if (start == 0L) start = n; t = (n - start) / 1e9f }
    }
    // Yükleme çubuğu: 2.5 sn'den sonra içerik beklenirken %90'a yaklaşır; hazır olunca %100 ve geçiş
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(2500)
        var waited = 0L
        while (!readyNow && waited < 30_000) {
            val target = 0.9f - 0.65f * exp(-waited / 2500f)
            progress.animateTo(target, tween(120, easing = LinearEasing))
            waited += 120
        }
        progress.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        kotlinx.coroutines.delay(200)
        exit.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
        onDone()
    }

    val stars = remember { val r = java.util.Random(7); List(110) { Star(r.nextFloat(), r.nextFloat() * 0.8f, 0.5f + r.nextFloat() * 1.4f, r.nextFloat() * 6.28f) } }
    // Parçacıklar F logosunun alanına (yaklaşık F şekli) toplanır
    val particles = remember {
        val r = java.util.Random(11)
        List(170) {
            val ang = r.nextFloat() * 6.283f; val dist = 0.6f + r.nextFloat() * 0.6f
            // F: dikey gövde + üst kol + orta kol (birim kare içinde, eğik)
            val part = r.nextInt(3)
            val (u, v) = when (part) {
                0 -> (0.12f + r.nextFloat() * 0.18f) to (0.1f + r.nextFloat() * 0.85f)
                1 -> (0.22f + r.nextFloat() * 0.65f) to (0.1f + r.nextFloat() * 0.14f)
                else -> (0.25f + r.nextFloat() * 0.38f) to (0.42f + r.nextFloat() * 0.13f)
            }
            val slant = (1f - v) * 0.12f
            Particle(cos(ang) * dist, sin(ang) * dist * 0.7f, u + slant - 0.5f, v - 0.5f, r.nextFloat() < 0.35f, r.nextFloat() * 0.35f, 1f + r.nextFloat() * 2.2f)
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = 1f - exit.value; scaleX = 1f + exit.value * 0.08f; scaleY = scaleX }
            .background(Color.Black)
    ) {
        val portrait = maxHeight > maxWidth
        val logoW: Dp = if (portrait) maxWidth * 0.5f else maxHeight * 0.36f
        val logoH = logoW * (460f / 600f)

        Canvas(Modifier.fillMaxSize()) { drawBackdrop(t, stars, portrait) }
        Canvas(Modifier.fillMaxSize()) { drawWaves(t) }

        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(logoW * 1.35f, logoH * 1.35f), contentAlignment = Alignment.Center) {
                // Dönen ışık halkaları
                Canvas(Modifier.fillMaxSize()) { drawRings(t) }
                // Parçacıklar → F
                Canvas(Modifier.fillMaxSize()) { drawParticles(t, particles, logoW.toPx(), logoH.toPx()) }
                val logoIn = smooth(1.35f, 1.85f, t)
                Image(
                    painterResource(com.iptvplayer.app.R.drawable.splash_f), null,
                    Modifier.size(logoW, logoH)
                        .graphicsLayer { alpha = logoIn; scaleX = 0.86f + 0.14f * logoIn; scaleY = scaleX; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            // Metal üzerinde kayan parlama
                            val s = ((t - 1.9f) / 0.9f)
                            if (s in 0f..1f) {
                                val x = -size.width * 0.4f + s * size.width * 1.8f
                                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                                    start = Offset(x - 60f, 0f), end = Offset(x + 60f, size.height)), blendMode = BlendMode.SrcAtop)
                            }
                        },
                )
            }
            val titleIn = smooth(1.8f, 2.5f, t)
            Text(
                splashTitle(),
                style = TextStyle(
                    brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFB8C4D6), Color(0xFF6E7B90), Color(0xFFE8EEF6))),
                    fontSize = (logoW.value * 0.30f).sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
                    letterSpacing = (logoW.value * 0.01f).sp, textAlign = TextAlign.Center,
                    shadow = androidx.compose.ui.graphics.Shadow(Red.copy(alpha = 0.7f), Offset(0f, 0f), 18f),
                ),
                modifier = Modifier.graphicsLayer { alpha = titleIn; translationY = (1f - titleIn) * 40f },
            )
            Spacer(Modifier.height(logoW * 0.12f))
            val barIn = smooth(2.45f, 2.8f, t)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.graphicsLayer { alpha = barIn }) {
                Canvas(Modifier.width(logoW * 1.4f).height(14.dp)) { drawBar(progress.value, t) }
                Spacer(Modifier.width(12.dp))
                Text("%${(progress.value * 100).toInt()}", color = Color.White, fontWeight = FontWeight.SemiBold,
                    fontSize = (logoW.value * 0.085f).coerceAtLeast(14f).sp, modifier = Modifier.width(56.dp))
            }
            Spacer(Modifier.height(logoW * 0.1f))
            Row(horizontalArrangement = Arrangement.spacedBy(logoW * 0.16f), modifier = Modifier.graphicsLayer { alpha = barIn * 0.85f }) {
                val ic = logoW * 0.13f
                for (k in 0 until 4) Canvas(Modifier.size(ic)) { drawIcon(k, smooth(2.6f + k * 0.12f, 3.0f + k * 0.12f, t)) }
            }
        }
    }
}

private fun splashTitle(): String {
    val name = com.iptvplayer.app.BuildConfig.APP_NAME
    return if (name == "F TV") "F IPTV" else name
}

private fun DrawScope.drawBackdrop(t: Float, stars: List<Star>, portrait: Boolean) {
    val w = size.width; val h = size.height
    val fadeIn = smooth(0f, 0.6f, t)
    drawRect(Brush.radialGradient(listOf(Navy, Color.Black), center = Offset(w / 2, h * 0.45f), radius = maxOf(w, h) * 0.8f), alpha = fadeIn)
    for (s in stars) {
        val tw = 0.45f + 0.55f * sin(t * 2.2f + s.ph)
        drawCircle(Color.White, s.r, Offset(s.x * w, s.y * h), alpha = 0.55f * tw * fadeIn)
    }
    // Ufukta dünya: mavi atmosfer kenarı + şehir ışıkları (0-0.5 sn'de belirir, logo gelince hafifçe söner)
    val earthA = smooth(0f, 0.5f, t) * (1f - 0.35f * smooth(2.4f, 3.2f, t))
    val R = w * (if (portrait) 1.6f else 1.1f)
    val cy = h + R - h * 0.16f
    val c = Offset(w / 2, cy)
    drawCircle(Brush.radialGradient(0.96f to Color.Transparent, 0.995f to ElecBlue.copy(alpha = 0.55f), 1f to Color.Transparent,
        center = c, radius = R * 1.03f), R * 1.03f, c, alpha = earthA)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF0B1630), Color(0xFF02040A)), center = Offset(w / 2, cy - R), radius = R * 0.5f), R, c, alpha = earthA)
    drawArc(IceBlue, 220f, 100f, false, Offset(c.x - R, c.y - R), Size(R * 2, R * 2), alpha = earthA * 0.9f, style = Stroke(3f))
    val rnd = java.util.Random(3)
    repeat(90) {
        val a = (240f + rnd.nextFloat() * 60f) * (PI / 180f).toFloat()
        val rr = R * (0.94f + rnd.nextFloat() * 0.055f)
        val p = Offset(c.x + cos(a) * rr, c.y + sin(a) * rr)
        if (p.y < h) drawCircle(Color(0xFFFFB45A), 0.8f + rnd.nextFloat() * 1.6f, p, alpha = earthA * (0.35f + 0.5f * rnd.nextFloat()))
    }
}

private fun DrawScope.wave(t: Float, color: Color, yBase: Float, amp: Float, freq: Float, speed: Float, ph: Float, width: Float, reveal: Float, fromLeft: Boolean) {
    val w = size.width; val h = size.height
    val path = Path()
    val steps = 48
    for (i in 0..steps) {
        val u = i / steps.toFloat()
        val x = if (fromLeft) u * w * reveal else w - u * w * reveal
        val y = h * yBase + amp * h * sin(u * freq * 6.283f + t * speed + ph) * (0.4f + 0.6f * u)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color.copy(alpha = 0.10f), style = Stroke(width * 6f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    drawPath(path, color.copy(alpha = 0.35f), style = Stroke(width * 2f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    drawPath(path, Color.White.copy(alpha = 0.5f), style = Stroke(width * 0.5f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
}

private fun DrawScope.drawWaves(t: Float) {
    val reveal = smooth(0.5f, 1.2f, t)
    if (reveal <= 0f) return
    val dim = 1f - 0.4f * smooth(1.8f, 2.6f, t)
    val s = min(size.width, size.height) / 400f
    for (k in 0 until 3) wave(t, ElecBlue.copy(alpha = dim), 0.6f + k * 0.035f, 0.07f, 0.8f + k * 0.15f, 1.4f + k * 0.3f, k * 1.3f, (2.2f - k * 0.5f) * s, reveal, true)
    for (k in 0 until 3) wave(t, Red.copy(alpha = dim), 0.52f + k * 0.04f, 0.06f, 0.9f + k * 0.12f, 1.1f + k * 0.35f, 2f + k, (2f - k * 0.5f) * s, reveal, false)
}

private fun DrawScope.drawRings(t: Float) {
    val a = smooth(1.2f, 1.9f, t)
    if (a <= 0f) return
    val c = center
    val r = min(size.width, size.height) * 0.5f
    val sweep = 120f + 150f * a
    rotate(t * 70f, c) {
        drawArc(Brush.sweepGradient(listOf(Color.Transparent, ElecBlue, IceBlue, Color.Transparent), c), -90f, sweep, false,
            Offset(c.x - r, c.y - r), Size(r * 2, r * 2), alpha = a, style = Stroke(r * 0.03f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    }
    rotate(-t * 55f + 160f, c) {
        val r2 = r * 0.92f
        drawArc(Brush.sweepGradient(listOf(Color.Transparent, Red, Color(0xFFFF8A8A), Color.Transparent), c), -90f, sweep * 0.8f, false,
            Offset(c.x - r2, c.y - r2), Size(r2 * 2, r2 * 2), alpha = a * 0.9f, style = Stroke(r * 0.022f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    }
    drawCircle(Brush.radialGradient(listOf(ElecBlue.copy(alpha = 0.18f), Color.Transparent), c, r), r, c, alpha = a)
}

private fun DrawScope.drawParticles(t: Float, ps: List<Particle>, lw: Float, lh: Float) {
    if (t < 0.6f || t > 2.3f) return
    val c = center
    val spread = min(size.width, size.height) * 1.1f
    val fade = 1f - smooth(1.75f, 2.3f, t)
    for (p in ps) {
        val k = smooth(0.7f + p.delay, 1.7f + p.delay * 0.3f, t)
        val sx = c.x + p.sx * spread; val sy = c.y + p.sy * spread
        val tx = c.x + p.tx * lw; val ty = c.y + p.ty * lh
        val x = sx + (tx - sx) * k; val y = sy + (ty - sy) * k
        val col = if (p.red) Red else IceBlue
        drawCircle(col, p.r * 3f, Offset(x, y), alpha = 0.12f * fade, blendMode = BlendMode.Plus)
        drawCircle(col, p.r, Offset(x, y), alpha = 0.9f * fade * smooth(0.6f, 0.9f, t), blendMode = BlendMode.Plus)
    }
}

private fun DrawScope.drawBar(p: Float, t: Float) {
    val h = size.height; val w = size.width
    val cr = CornerRadius(h / 2, h / 2)
    drawRoundRect(Color(0xFF0A1530), cornerRadius = cr)
    drawRoundRect(IceBlue.copy(alpha = 0.6f), cornerRadius = cr, style = Stroke(1.5f))
    val fw = (w - 4f) * p
    if (fw > 1f) {
        drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF0B5BD8), ElecBlue, IceBlue), 0f, w), Offset(2f, 2f), Size(fw, h - 4f), CornerRadius((h - 4) / 2, (h - 4) / 2))
        // Akan parıltı
        val gx = 2f + ((t * 0.6f) % 1f) * fw
        drawRoundRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), gx - 40f, gx + 40f),
            Offset(2f, 2f), Size(fw, h - 4f), CornerRadius((h - 4) / 2, (h - 4) / 2))
        drawCircle(IceBlue.copy(alpha = 0.35f), h * 1.1f, Offset(2f + fw, h / 2), blendMode = BlendMode.Plus)
    }
}

/** Çizgisel küçük simgeler: TV, film (klaket), dizi (makara), canlı yayın (oynat). */
private fun DrawScope.drawIcon(k: Int, a: Float) {
    if (a <= 0f) return
    val w = size.width; val h = size.height
    val st = Stroke(w * 0.06f, cap = StrokeCap.Round)
    val col = Color.White.copy(alpha = 0.9f * a)
    when (k) {
        0 -> {
            drawRoundRect(col, Offset(w * 0.08f, h * 0.28f), Size(w * 0.84f, h * 0.56f), CornerRadius(w * 0.08f), style = st)
            drawLine(col, Offset(w * 0.38f, h * 0.08f), Offset(w * 0.5f, h * 0.26f), st.width, StrokeCap.Round)
            drawLine(col, Offset(w * 0.62f, h * 0.08f), Offset(w * 0.5f, h * 0.26f), st.width, StrokeCap.Round)
            drawLine(col, Offset(w * 0.3f, h * 0.94f), Offset(w * 0.7f, h * 0.94f), st.width, StrokeCap.Round)
        }
        1 -> {
            drawRoundRect(col, Offset(w * 0.1f, h * 0.38f), Size(w * 0.8f, h * 0.52f), CornerRadius(w * 0.06f), style = st)
            drawRoundRect(col, Offset(w * 0.1f, h * 0.16f), Size(w * 0.8f, h * 0.18f), CornerRadius(w * 0.04f), style = st)
            for (i in 0 until 3) { val x = w * (0.28f + i * 0.2f); drawLine(col, Offset(x, h * 0.16f), Offset(x + w * 0.08f, h * 0.34f), st.width) }
            drawLine(col, Offset(w * 0.3f, h * 0.6f), Offset(w * 0.7f, h * 0.6f), st.width, StrokeCap.Round)
        }
        2 -> {
            val c = center; val r = w * 0.42f
            drawCircle(col, r, c, style = st)
            for (i in 0 until 5) {
                val ang = i * 72f * (PI / 180f).toFloat() - 1.57f
                drawCircle(col, r * 0.2f, Offset(c.x + cos(ang) * r * 0.55f, c.y + sin(ang) * r * 0.55f), style = st)
            }
            drawCircle(col, r * 0.08f, c)
        }
        else -> {
            drawRoundRect(col, Offset(w * 0.08f, h * 0.18f), Size(w * 0.84f, h * 0.6f), CornerRadius(w * 0.08f), style = st)
            val p = Path().apply { moveTo(w * 0.42f, h * 0.34f); lineTo(w * 0.64f, h * 0.48f); lineTo(w * 0.42f, h * 0.62f); close() }
            drawPath(p, col, style = st)
            drawLine(col, Offset(w * 0.3f, h * 0.92f), Offset(w * 0.7f, h * 0.92f), st.width, StrokeCap.Round)
        }
    }
}

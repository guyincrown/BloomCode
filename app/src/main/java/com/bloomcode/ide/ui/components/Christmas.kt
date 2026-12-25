package com.bloomcode.ide.ui.components

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.BloomShape
import com.bloomcode.ide.ui.theme.LocalIsDark
import com.bloomcode.ide.ui.theme.LocalSettings
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The Christmas event: 1 December to 6 January, and only while the "Christmas theme" setting is on. */
object Festive {
    const val PREFS = "festive"
    const val WELCOME_SEEN = "welcome_2026_seen"

    /** True once the app has been installed over an older copy, so a brand new install does not count. */
    fun isUpdate(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).let { it.lastUpdateTime > it.firstInstallTime }
    }.getOrDefault(false)

    fun inSeason(now: Calendar = Calendar.getInstance()): Boolean {
        val month = now.get(Calendar.MONTH)
        return month == Calendar.DECEMBER || (month == Calendar.JANUARY && now.get(Calendar.DAY_OF_MONTH) <= 6)
    }
}

private val Red = Color(0xFFE5383B)
private val Green = Color(0xFF138A4E)
private val DarkGreen = Color(0xFF0B6B3A)
private val Gold = Color(0xFFFFD43B)
private val Sky = Color(0xFF38AEE0)
private val Snow = Color(0xFFF4F7FA)
private val Coal = Color(0xFF22262B)
private val Orange = Color(0xFFF08A24)

/**
 * 0..1 over and over, updated about 30 times a second so the decorations stay cheap on fast screens.
 * Stays at 0 when animations are off. Read the value inside a draw block only.
 */
@Composable
private fun loop(millis: Int): State<Float> {
    val value = remember { mutableFloatStateOf(0f) }
    val animations = LocalSettings.current.animations
    LaunchedEffect(millis, animations) {
        if (!animations) { value.floatValue = 0f; return@LaunchedEffect }
        val start = withFrameMillis { it }
        var last = start
        while (true) {
            withFrameMillis { now ->
                if (now - last >= 32) {
                    last = now
                    value.floatValue = ((now - start) % millis) / millis.toFloat()
                }
            }
        }
    }
    return value
}

private class Flake(val x: Float, val y: Float, val radius: Float, val falls: Int, val sway: Float)

/** Falling snow. It only draws, so every touch goes to whatever is underneath. */
@Composable
fun SnowFall(modifier: Modifier = Modifier, count: Int = 40, tint: Color? = null) {
    if (!LocalSettings.current.animations) return
    val flakes = remember(count) {
        val r = Random(25)
        List(count) { Flake(r.nextFloat(), r.nextFloat(), 1f + r.nextFloat() * 2f, 1 + r.nextInt(3), r.nextFloat()) }
    }
    val color = tint ?: if (LocalIsDark.current) Color.White.copy(alpha = 0.55f) else Color(0xFF7FB2E5).copy(alpha = 0.6f)
    val t = loop(24_000)
    Canvas(modifier.fillMaxSize().graphicsLayer()) {
        val time = t.value
        flakes.forEach { f ->
            // Whole numbers of falls and sways per cycle, so the loop has no visible jump.
            val y = (f.y + time * f.falls) % 1f
            val x = f.x + 0.02f * sin((time * 4 + f.sway) * 2 * PI).toFloat()
            drawCircle(color, f.radius.dp.toPx(), Offset(x * size.width, y * size.height))
        }
    }
}

/** A row of blinking fairy lights. */
@Composable
fun FairyLights(modifier: Modifier = Modifier) {
    val t = loop(1800)
    val step4 by remember(t) { derivedStateOf { (t.value * 4).toInt() % 2 } }
    Canvas(modifier.fillMaxWidth().height(18.dp).graphicsLayer()) {
        val colors = listOf(Red, Gold, Green, Sky)
        val step = 28.dp.toPx()
        val n = (size.width / step).toInt() + 1
        for (i in 0 until n) {
            val x = i * step
            val wire = Path().apply { moveTo(x, 2.dp.toPx()); quadraticTo(x + step / 2, 10.dp.toPx(), x + step, 2.dp.toPx()) }
            drawPath(wire, DarkGreen, style = Stroke(1.5.dp.toPx()))
            val lit = (i + step4) % 2 == 0
            val c = colors[i % colors.size]
            val at = Offset(x + step / 2, 11.dp.toPx())
            if (lit) drawCircle(c.copy(alpha = 0.25f), 7.dp.toPx(), at)
            drawCircle(if (lit) c else c.copy(alpha = 0.45f), 3.5.dp.toPx(), at)
        }
    }
}

private fun DrawScope.tree(cx: Float, base: Float, height: Float) {
    for (i in 0..2) {
        val top = base - height + i * height * 0.24f
        val half = height * (0.22f + i * 0.08f)
        val bottom = top + height * 0.44f
        drawPath(Path().apply { moveTo(cx, top); lineTo(cx + half, bottom); lineTo(cx - half, bottom); close() }, if (i % 2 == 0) Green else DarkGreen)
    }
}

/** A snow globe with a tree inside and snow drifting down. */
@Composable
fun SnowGlobe(modifier: Modifier = Modifier) {
    val t = loop(6000)
    Canvas(modifier.graphicsLayer()) {
        val w = size.minDimension
        val center = Offset(w / 2, w * 0.45f)
        val radius = w * 0.43f
        val glass = Path().apply { addOval(Rect(center, radius)) }
        clipPath(glass) {
            drawCircle(Sky, radius, center)
            tree(w / 2, w * 0.70f, w * 0.50f)
            drawRect(Snow, Offset(0f, w * 0.68f), Size(w, w * 0.3f))
            val time = t.value
            for (i in 0 until 22) {
                val x = ((i * 37) % 100) / 100f * w
                val y = (((i * 61) % 100) / 100f + time * (1 + i % 2)) % 1f * w * 0.72f
                drawCircle(Color.White, w * 0.012f, Offset(x, y))
            }
        }
        drawCircle(Color.White.copy(alpha = 0.5f), radius, center, style = Stroke(w * 0.015f))
        drawCircle(Gold, w * 0.045f, Offset(w / 2, w * 0.20f))
        drawRoundRect(Red, Offset(w * 0.14f, w * 0.77f), Size(w * 0.72f, w * 0.19f), CornerRadius(w * 0.07f))
        drawRect(Snow, Offset(w * 0.14f, w * 0.75f), Size(w * 0.72f, w * 0.06f))
    }
}

/** A snowman in a Santa hat who waves. */
@Composable
fun Snowman(modifier: Modifier = Modifier) {
    val t = loop(1600)
    Canvas(modifier.graphicsLayer()) {
        val w = size.minDimension
        val wave = sin(t.value * 2 * PI).toFloat() * 10f
        fun at(x: Float, y: Float) = Offset(w * x, w * y)
        drawOval(Color.Black.copy(alpha = 0.18f), at(0.22f, 0.92f), Size(w * 0.56f, w * 0.06f))
        rotate(wave, at(0.37f, 0.56f)) { drawLine(Color(0xFF8B5A2B), at(0.37f, 0.56f), at(0.14f, 0.43f), w * 0.022f, StrokeCap.Round); drawCircle(Red, w * 0.045f, at(0.14f, 0.43f)) }
        rotate(-wave, at(0.63f, 0.56f)) { drawLine(Color(0xFF8B5A2B), at(0.63f, 0.56f), at(0.86f, 0.43f), w * 0.022f, StrokeCap.Round); drawCircle(Red, w * 0.045f, at(0.86f, 0.43f)) }
        drawCircle(Snow, w * 0.21f, at(0.5f, 0.74f))
        drawCircle(Snow, w * 0.16f, at(0.5f, 0.52f))
        drawCircle(Snow, w * 0.13f, at(0.5f, 0.33f))
        drawCircle(Coal, w * 0.016f, at(0.455f, 0.31f))
        drawCircle(Coal, w * 0.016f, at(0.545f, 0.31f))
        drawPath(Path().apply { moveTo(w * 0.50f, w * 0.335f); lineTo(w * 0.60f, w * 0.36f); lineTo(w * 0.50f, w * 0.375f); close() }, Orange)
        drawRoundRect(Red, at(0.38f, 0.42f), Size(w * 0.24f, w * 0.06f), CornerRadius(w * 0.03f))
        drawRoundRect(Red, at(0.54f, 0.44f), Size(w * 0.07f, w * 0.18f), CornerRadius(w * 0.03f))
        listOf(0.54f, 0.64f, 0.74f).forEach { drawCircle(Orange, w * 0.016f, at(0.47f, it)) }
        drawPath(Path().apply { moveTo(w * 0.37f, w * 0.24f); quadraticTo(w * 0.47f, w * 0.01f, w * 0.71f, w * 0.14f); lineTo(w * 0.61f, w * 0.24f); close() }, Red)
        drawRoundRect(Color.White, at(0.36f, 0.21f), Size(w * 0.28f, w * 0.055f), CornerRadius(w * 0.028f))
        drawCircle(Color.White, w * 0.035f, at(0.71f, 0.145f))
    }
}

/** The greeting card at the top of the Projects screen. */
@Composable
fun ChristmasBanner(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clip(BloomShape.card).background(Bloom.colors.tile)) {
        FairyLights()
        Row(Modifier.padding(start = 12.dp, end = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SnowGlobe(Modifier.size(64.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Merry Christmas!", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text("Happy coding this holiday. From Bloom.", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            }
        }
    }
}

/** Night sky: twinkling stars, a moon, fireworks and Santa's sleigh. */
@Composable
private fun NightSky(modifier: Modifier = Modifier) {
    val stars = remember { Random(25).let { r -> List(90) { Offset(r.nextFloat(), r.nextFloat() * 0.65f) to r.nextFloat() } } }
    val twinkle = loop(3000)
    val burst = loop(4000)
    val flight = loop(11_000)
    val animations = LocalSettings.current.animations
    Canvas(modifier.fillMaxSize().graphicsLayer()) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF070B1D), Color(0xFF22386B))))
        val moon = Offset(size.width * 0.86f, size.height * 0.08f)
        drawCircle(Color(0x1AFFF0C8), size.minDimension * 0.1f, moon)
        drawCircle(Color(0xFFFFF0C8), size.minDimension * 0.06f, moon)
    }
    Canvas(modifier.fillMaxSize().graphicsLayer()) {
        stars.forEach { (p, phase) ->
            val alpha = 0.45f + 0.45f * sin((twinkle.value + phase) * 2 * PI).toFloat()
            drawCircle(Color.White.copy(alpha = alpha), (0.6f + phase).dp.toPx(), Offset(p.x * size.width, p.y * size.height))
        }
        val small = size.minDimension
        if (!animations) return@Canvas

        listOf(Triple(Gold, Offset(0.14f, 0.34f), 0f), Triple(Color(0xFFFF6B6B), Offset(0.84f, 0.30f), 0.33f), Triple(Sky, Offset(0.24f, 0.07f), 0.66f))
            .forEach { (color, at, delay) ->
                val p = ((burst.value + delay) % 1f) * 2.6f
                if (p <= 1f) {
                    val reach = small * 0.16f * (1f - (1f - p) * (1f - p))
                    for (i in 0 until 18) {
                        val a = i / 18f * 2 * PI
                        val dot = Offset(
                            at.x * size.width + cos(a).toFloat() * reach,
                            at.y * size.height + sin(a).toFloat() * reach + p * p * small * 0.05f,
                        )
                        drawCircle(color.copy(alpha = 1f - p), 2.5.dp.toPx(), dot)
                    }
                }
            }

        val s = small * 0.05f
        val x = -6 * s + flight.value * (size.width + 12 * s)
        val y = size.height * (0.13f - 0.07f * flight.value)
        sleigh(x, y, s)
    }
}

private fun DrawScope.sleigh(x: Float, y: Float, s: Float) {
    val body = Color(0xFFD9A066)
    fun line(width: Float, from: Offset, to: Offset) = drawLine(body, from, to, width, StrokeCap.Round)
    for (i in 0..2) {
        val rx = x + s * (1.5f + i * 1.1f)
        val ry = y - s * 0.12f * i
        drawOval(body, Offset(rx - s * 0.34f, ry - s * 0.17f), Size(s * 0.68f, s * 0.34f))
        line(s * 0.12f, Offset(rx + s * 0.22f, ry - s * 0.06f), Offset(rx + s * 0.42f, ry - s * 0.34f))
        drawCircle(body, s * 0.11f, Offset(rx + s * 0.46f, ry - s * 0.36f))
        line(s * 0.05f, Offset(rx + s * 0.42f, ry - s * 0.45f), Offset(rx + s * 0.34f, ry - s * 0.68f))
        listOf(-0.2f to -0.38f, -0.1f to -0.16f, 0.14f to 0.3f, 0.24f to 0.48f)
            .forEach { (a, b) -> line(s * 0.06f, Offset(rx + a * s, ry + s * 0.08f), Offset(rx + b * s, ry + s * 0.4f)) }
        if (i == 2) drawCircle(Color(0xFFFF4D4D), s * 0.07f, Offset(rx + s * 0.57f, ry - s * 0.34f))
    }
    line(s * 0.04f, Offset(x + s * 0.4f, y - s * 0.1f), Offset(x + s * 3.9f, y - s * 0.45f))
    drawPath(Path().apply {
        moveTo(x - s * 0.6f, y - s * 0.35f); lineTo(x - s * 0.35f, y + s * 0.18f); lineTo(x + s * 0.55f, y + s * 0.18f)
        lineTo(x + s * 0.7f, y - s * 0.18f); lineTo(x + s * 0.2f, y - s * 0.12f); close()
    }, body)
    line(s * 0.07f, Offset(x - s * 0.5f, y + s * 0.34f), Offset(x + s * 0.62f, y + s * 0.34f))
    drawCircle(body, s * 0.2f, Offset(x, y - s * 0.34f))
    drawCircle(body, s * 0.13f, Offset(x + s * 0.06f, y - s * 0.58f))
    drawCircle(body, s * 0.24f, Offset(x - s * 0.35f, y - s * 0.38f))
}

private fun treeHeight(area: Size) = minOf(area.width * 0.32f, area.height * 0.7f)

/** Where the two trees stand (the foot of each) and how tall they are. */
private fun treeSpots(area: Size, height: Float) = listOf(
    Offset(area.width * 0.14f, area.height * 0.84f) to height,
    Offset(area.width * 0.86f, area.height * 0.82f) to height * 1.1f,
)

/** Snowy hills, two decorated trees and the waving snowman. */
@Composable
private fun WinterScene(height: Dp, modifier: Modifier = Modifier) {
    val t = loop(1000)
    val step by remember(t) { derivedStateOf { (t.value * 2).toInt() } }
    Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.BottomCenter) {
        // Hills and trees never move: their shapes are built once per size.
        Spacer(Modifier.fillMaxSize().graphicsLayer().drawWithCache {
            fun hill(top: Float, amp: Float, phase: Float) = Path().apply {
                moveTo(0f, size.height)
                for (i in 0..40) lineTo(size.width * i / 40f, size.height * (top + sin(i / 8f + phase) * amp))
                lineTo(size.width, size.height); close()
            }
            val far = hill(0.66f, 0.05f, 1f)
            val near = hill(0.85f, 0.03f, 3.6f)
            val h = treeHeight(size)
            onDrawBehind {
                drawPath(far, Color(0xFF9FB6E0))
                treeSpots(size, h).forEach { (at, tall) ->
                    drawRect(Color(0xFF5B3A22), Offset(at.x - tall * 0.05f, at.y - tall * 0.12f), Size(tall * 0.1f, tall * 0.12f))
                    tree(at.x, at.y - tall * 0.08f, tall * 0.92f)
                    drawCircle(Gold, tall * 0.05f, Offset(at.x, at.y - tall))
                }
                drawPath(near, Color(0xFFE8EEFB))
            }
        })
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val bulbs = listOf(Offset(0f, -0.74f), Offset(-0.09f, -0.5f), Offset(0.1f, -0.42f), Offset(-0.14f, -0.26f), Offset(0.04f, -0.24f), Offset(0.18f, -0.22f))
            treeSpots(size, treeHeight(size)).forEach { (at, tall) ->
                bulbs.forEachIndexed { i, d ->
                    drawCircle(if ((i + step) % 2 == 0) Gold else Color(0xFFFF6B6B), tall * 0.025f, Offset(at.x + d.x * tall, at.y + d.y * tall))
                }
            }
        }
        Snowman(Modifier.padding(bottom = height * 0.06f).size(minOf(height * 0.8f, 200.dp)))
    }
}

/**
 * The one-time Merry Christmas screen, shown on the first launch after updating. [onSeen] is called as soon as it appears,
 * so it never comes back, even if the app is closed straight away.
 */
@Composable
fun ChristmasWelcome(name: String?, onSeen: () -> Unit, onMakeCard: () -> Unit, onClose: () -> Unit) {
    LaunchedEffect(Unit) { onSeen() }
    BackHandler { onClose() }

    // White status bar icons over the night sky, whatever the app theme is.
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val lightStatus = bars?.isAppearanceLightStatusBars
        val lightNavigation = bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = true
        onDispose {
            if (lightStatus != null) bars?.isAppearanceLightStatusBars = lightStatus
            if (lightNavigation != null) bars?.isAppearanceLightNavigationBars = lightNavigation
        }
    }

    val animations = LocalSettings.current.animations
    val entry = remember { Animatable(if (animations) 0f else 1f) }
    LaunchedEffect(Unit) { entry.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 60f)) }
    val pop = Modifier.graphicsLayer {
        alpha = entry.value.coerceIn(0f, 1f)
        scaleX = 0.6f + 0.4f * entry.value
        scaleY = scaleX
        translationY = (1f - entry.value) * 40.dp.toPx()
    }
    val silent = remember { MutableInteractionSource() }

    // The empty clickable keeps taps from reaching the app behind.
    BoxWithConstraints(Modifier.fillMaxSize().clickable(silent, null) {}) {
        val sceneHeight = (maxHeight - 440.dp).coerceIn(190.dp, 340.dp)
        NightSky()
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.statusBarsPadding().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                FairyLights()
                Spacer(Modifier.height(28.dp))
                Column(pop, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Merry", color = Color.White, fontSize = 52.sp, fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold)
                    Text(
                        "Christmas",
                        style = MaterialTheme.typography.displayMedium.merge(TextStyle(
                            brush = Brush.horizontalGradient(listOf(Color(0xFFFFB703), Color(0xFFFFF3B0), Color(0xFFFFD43B))),
                            fontSize = 48.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                        )),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (!name.isNullOrBlank()) Text("Dear $name,", color = Gold, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Thank you for building with BloomCode. Wishing you happy holidays, bug-free code and a wonderful 2027.",
                    color = Color.White, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(12.dp))
            WinterScene(sceneHeight)
            Column(
                Modifier.fillMaxWidth().background(Color(0xFFE8EEFB)).navigationBarsPadding().padding(horizontal = 28.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC1121F), contentColor = Color.White),
                    modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                ) { Text("Start coding") }
                TextButton(onClick = { onClose(); onMakeCard() }, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF0B6B3A))) {
                    Text("Make my Christmas card")
                }
            }
        }
        SnowFall(count = 70, tint = Color.White.copy(alpha = 0.8f))
    }
}

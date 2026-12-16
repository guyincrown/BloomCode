package com.bloomcode.ide.ui.components

import androidx.compose.animation.core.InfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.R
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.LocalSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** What Bloom is doing. Every mood is a pure graphicsLayer transform on the same four layers (no recomposition per frame). */
enum class BloomMood(val label: String) {
    Wave("Wave"),           // breathing + a waving burst every few seconds (default)
    Talk("Talk"),           // little bobs and sways with a light arm gesture
    Hop("Hop"),             // happy jumps with a squash on landing
    Cheer("Cheer"),         // faster jumps, tilt and a quick wave
    Think("Think"),         // slow head-tilt sway
    Dance("Dance"),         // side to side groove, arm swinging
    Twirl("Twirl"),         // spins around like a coin, then rests
    Flip("Flip"),           // jumps and does a full backflip
    Nod("Nod"),             // "yes!": two nods, then rests
    Shake("Shake"),         // "no": quick head shake that fades out
    Sleepy("Sleepy"),       // heavy eyes, slow drooping sway
    Wink("Wink"),           // winks with one eye
    Surprised("Surprised"), // pops bigger with a gasp, arm flies up
    Laugh("Laugh"),         // fast giggle bounce, squinting eyes
    Present("Present"),     // arm sweeps out like it is showing you something
    Float("Float"),         // hovers and drifts
    Love("Love"),           // heartbeat pulse
    Peek("Peek"),           // pops up from below, waves, ducks down again
    Excited("Excited"),     // jittery bounce with a fast wave
}

/**
 * Bloom, the BloomCode mascot. Four flat vector layers (base, blink lids, arm, hand) that share one 240x240 viewport,
 * so every animation is a pure graphicsLayer transform. Static when Settings > animations is off.
 */
@Composable
fun BloomMascot(modifier: Modifier = Modifier, size: Dp = 160.dp, mood: BloomMood = BloomMood.Wave) {
    if (LocalSettings.current.animations) LiveMascot(modifier, size, mood)
    else MascotLayers(modifier, size, Pose())
}

/** Where each moving part is right now. All lambdas are read inside graphicsLayer blocks only. */
private class Pose(
    val body: GraphicsLayerScope.() -> Unit = {},
    val arm: () -> Float = { 0f },     // arm rotation around the shoulder, degrees
    val hand: () -> Float = { 0f },    // hand rotation around the wrist, degrees
    val lids: () -> Float = { 0f },    // extra eyelid closure 0..1 (on top of the natural blink)
    val wink: Boolean = false,         // lids close over the left eye only
)

private const val TAU = (2.0 * PI).toFloat()
private const val PI_F = PI.toFloat()

private fun ease(p: Float): Float { val x = p.coerceIn(0f, 1f); return x * x * (3f - 2f * x) }
/** 0 outside [start, start+width], a smooth 0..1..0 hump inside it. */
private fun bump(p: Float, start: Float, width: Float): Float = if (p < start || p > start + width) 0f else sin(PI_F * (p - start) / width)

/** 0..1 progress -> -1..1 swing: three smooth waves in the first 60% of the cycle, then rest. */
private fun waveSwing(p: Float): Float {
    val burst = 0.6f
    if (p < 0f || p >= burst) return 0f
    val u = p / burst
    return sin(PI_F * u) * sin(6f * PI_F * u)
}

private val LeftEyeOnly = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, 0f, size.width / 2f, size.height))
}

/** One jump per cycle: rises on a sine arc, squashes just before it lands. */
private fun GraphicsLayerScope.hop(p: Float, height: Float) {
    val s = abs(sin(PI_F * p))
    val squash = (1f - s).pow(5)
    transformOrigin = TransformOrigin(0.5f, 1f)
    translationY = -s * height * density
    scaleY = 1f - 0.08f * squash + 0.04f * s
    scaleX = 1f + 0.06f * squash - 0.02f * s
}

@Composable
private fun InfiniteTransition.loop(ms: Int, label: String): State<Float> =
    animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing)), label = label)

@Composable
private fun LiveMascot(modifier: Modifier, size: Dp, mood: BloomMood) {
    val clock = rememberInfiniteTransition(label = "bloom-mascot")
    val wave = clock.loop(4600, "wave")      // waving burst + idle rest
    val bob = clock.loop(3400, "bob")        // slow breathing
    val slow = clock.loop(2600, "slow")      // dance, float, present, sleepy
    val cycle = clock.loop(3200, "cycle")    // one-shot moves with a rest: twirl, flip, nod, shake, wink, surprised, peek
    val beat = clock.loop(1300, "beat")      // hops and heartbeat
    val quick = clock.loop(1500, "quick")    // fast waving
    val talk = clock.loop(760, "talk")       // talking bounce
    val fast = clock.loop(420, "fast")       // laugh and excited jitter
    val blink = clock.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes { durationMillis = 4200; 0f at 0; 0f at 3880; 1f at 3980; 1f at 4030; 0f at 4150 }),
        label = "blink",
    )
    val pose = when (mood) {
        BloomMood.Wave -> Pose(
            body = { translationY = sin(bob.value * TAU) * 2.5f * density },
            arm = { 3.5f * waveSwing(wave.value - 0.012f) }, hand = { 17f * waveSwing(wave.value) },
        )
        BloomMood.Talk -> Pose(
            body = { val t = talk.value * TAU; translationY = sin(t) * 3f * density; rotationZ = sin(t * 0.5f) * 2.5f; scaleY = 1f + 0.018f * sin(t * 2f) },
            arm = { 1.6f * waveSwing(wave.value - 0.012f) }, hand = { 7.5f * waveSwing(wave.value) },
        )
        BloomMood.Hop -> Pose(body = { hop(beat.value, 14f) })
        BloomMood.Cheer -> Pose(
            body = { hop(beat.value, 20f); rotationZ = sin(beat.value * TAU) * 5f },
            arm = { 3.5f * waveSwing(quick.value - 0.012f) }, hand = { 17f * waveSwing(quick.value) },
        )
        BloomMood.Think -> Pose(body = {
            translationY = sin(bob.value * TAU + 1f) * 2f * density
            rotationZ = sin(bob.value * TAU) * 5f
        })
        BloomMood.Dance -> Pose(
            body = {
                val t = slow.value * TAU
                transformOrigin = TransformOrigin(0.5f, 1f)
                rotationZ = sin(t) * 7f
                translationX = sin(t) * 7f * density
                translationY = -abs(sin(t)) * 5f * density
                scaleY = 1f + 0.03f * sin(t * 2f)
            },
            arm = { sin(slow.value * TAU + 1f) * 14f }, hand = { sin(slow.value * TAU * 2f) * 18f },
        )
        BloomMood.Twirl -> Pose(body = {
            val p = cycle.value
            val u = (p / 0.5f).coerceIn(0f, 1f)
            cameraDistance = 14f * density
            rotationY = 360f * ease(u)
            translationY = -sin(PI_F * u) * 8f * density
            if (p > 0.5f) translationY = sin(bob.value * TAU) * 2.5f * density
        })
        BloomMood.Flip -> Pose(body = {
            val p = cycle.value
            val u = (p / 0.55f).coerceIn(0f, 1f)
            translationY = -sin(PI_F * u) * 26f * density
            rotationZ = -360f * ease(u)
            val settle = bump(p, 0.55f, 0.14f)
            transformOrigin = TransformOrigin(0.5f, 1f)
            scaleY = 1f - 0.09f * settle
            scaleX = 1f + 0.06f * settle
        })
        BloomMood.Nod -> Pose(body = {
            val p = cycle.value
            val nod = if (p < 0.4f) (1f - kotlin.math.cos(TAU * 2f * (p / 0.4f))) / 2f else 0f
            transformOrigin = TransformOrigin(0.5f, 1f)
            translationY = nod * 6f * density
            scaleY = 1f - 0.04f * nod
            if (p >= 0.4f) translationY = sin(bob.value * TAU) * 2f * density
        })
        BloomMood.Shake -> Pose(body = {
            val p = cycle.value
            if (p < 0.5f) {
                val amp = 1f - p / 0.5f
                val s = sin(TAU * 5f * (p / 0.5f)) * amp
                rotationZ = s * 7f
                translationX = s * 4f * density
            } else translationY = sin(bob.value * TAU) * 2f * density
        })
        BloomMood.Sleepy -> Pose(
            body = {
                val t = slow.value * TAU
                transformOrigin = TransformOrigin(0.5f, 1f)
                rotationZ = sin(t) * 3f - 2f
                scaleY = 1f + 0.015f * sin(t) - 0.02f
                translationY = sin(t) * 2f * density
            },
            lids = { (0.78f + 0.22f * sin(slow.value * TAU)).coerceIn(0f, 1f) },
        )
        BloomMood.Wink -> Pose(
            body = { translationY = sin(bob.value * TAU) * 2f * density; rotationZ = 4f * bump(cycle.value, 0.30f, 0.30f) },
            lids = { bump(cycle.value, 0.30f, 0.30f).let { if (it > 0.05f) 1f else 0f } },
            hand = { 10f * bump(cycle.value, 0.30f, 0.30f) },
            wink = true,
        )
        BloomMood.Surprised -> Pose(
            body = {
                val p = cycle.value
                val pop = if (p < 0.1f) ease(p / 0.1f) else if (p < 0.35f) 1f - ease((p - 0.1f) / 0.25f) else 0f
                scaleX = 1f + 0.12f * pop; scaleY = 1f + 0.12f * pop
                translationY = -12f * pop * density
                if (p >= 0.35f) translationY = sin(bob.value * TAU) * 2f * density
            },
            arm = { val p = cycle.value; -9f * (if (p < 0.1f) ease(p / 0.1f) else if (p < 0.35f) 1f - ease((p - 0.1f) / 0.25f) else 0f) },
        )
        BloomMood.Laugh -> Pose(
            body = {
                val t = fast.value * TAU
                transformOrigin = TransformOrigin(0.5f, 1f)
                translationY = -abs(sin(t * 0.5f)) * 6f * density
                rotationZ = sin(t) * 3f
                scaleY = 1f + 0.03f * sin(t)
            },
            lids = { 0.6f }, arm = { sin(fast.value * TAU) * 3f }, hand = { sin(fast.value * TAU * 2f) * 14f },
        )
        BloomMood.Present -> Pose(
            body = { val t = slow.value * TAU; translationY = sin(bob.value * TAU) * 2f * density; rotationZ = -sin(t) * 2f },
            arm = { sin(slow.value * TAU) * 9f - 7f }, hand = { sin(slow.value * TAU + 1f) * 14f },
        )
        BloomMood.Float -> Pose(
            body = {
                val t = slow.value * TAU
                translationY = sin(t) * 9f * density
                rotationZ = sin(t + 1.5f) * 4f
                scaleX = 1f + 0.015f * sin(t); scaleY = scaleX
            },
            arm = { sin(slow.value * TAU) * 4f }, hand = { sin(slow.value * TAU + 1f) * 8f },
        )
        BloomMood.Love -> Pose(body = {
            val p = beat.value
            val pulse = max(bump(p, 0f, 0.16f), 0.7f * bump(p, 0.2f, 0.16f))
            scaleX = 1f + 0.07f * pulse; scaleY = scaleX
            rotationZ = sin(bob.value * TAU) * 2f
        })
        BloomMood.Peek -> Pose(
            body = {
                val p = cycle.value
                val down = when {
                    p < 0.2f -> 1f - ease(p / 0.2f)
                    p < 0.75f -> 0f
                    p < 0.92f -> ease((p - 0.75f) / 0.17f)
                    else -> 1f
                }
                translationY = down * 0.5f * this.size.height
            },
            arm = { 3.5f * waveSwing((cycle.value - 0.2f) * 1.5f - 0.012f) }, hand = { 17f * waveSwing((cycle.value - 0.2f) * 1.5f) },
        )
        BloomMood.Excited -> Pose(
            body = {
                val t = fast.value * TAU
                translationY = -abs(sin(talk.value * PI_F)) * 9f * density
                rotationZ = sin(t) * 3f
                scaleY = 1f + 0.02f * sin(t * 2f)
            },
            arm = { 3.5f * waveSwing(quick.value - 0.012f) }, hand = { 17f * waveSwing(quick.value) },
        )
    }
    MascotLayers(modifier, size, pose, { blink.value })
}

@Composable
private fun MascotLayers(modifier: Modifier, size: Dp, pose: Pose, blink: () -> Float = { 0f }) {
    Box(modifier.size(size).graphicsLayer(pose.body)) {
        Image(painterResource(R.drawable.bloom_mascot_base), "Bloom, the BloomCode mascot", Modifier.fillMaxSize())
        // Eyelids close from the top of the eyes (y = 101 of 240). A wink clips them to the left half of the face.
        Image(
            painterResource(R.drawable.bloom_mascot_blink), null,
            Modifier.fillMaxSize().graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, 101f / 240f)
                scaleY = if (pose.wink) pose.lids() else max(blink(), pose.lids())
                shape = if (pose.wink) LeftEyeOnly else RectangleShape
                clip = pose.wink
            },
        )
        // Arm sways around the shoulder (176,196); the hand flicks around the wrist (207,148) and is tucked under the cuff.
        Box(Modifier.fillMaxSize().graphicsLayer { transformOrigin = TransformOrigin(176f / 240f, 196f / 240f); rotationZ = pose.arm() }) {
            Image(
                painterResource(R.drawable.bloom_mascot_hand), null,
                Modifier.fillMaxSize().graphicsLayer { transformOrigin = TransformOrigin(207f / 240f, 148f / 240f); rotationZ = pose.hand() },
            )
            Image(painterResource(R.drawable.bloom_mascot_arm), null, Modifier.fillMaxSize())
        }
    }
}

/** Every mood on one card: tap a name to see Bloom do it. Used in Settings > About. */
@Composable
fun BloomMoodGallery(modifier: Modifier = Modifier) {
    var mood by remember { mutableStateOf(BloomMood.Wave) }
    Column(modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BloomMascot(size = 150.dp, mood = mood)
        Text("Bloom's moves", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text("Tap one to watch", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
        Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BloomMood.values().forEach { m -> BloomChip(m.label, m == mood, { mood = m }) }
        }
    }
}

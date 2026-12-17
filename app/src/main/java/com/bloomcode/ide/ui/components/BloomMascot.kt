package com.bloomcode.ide.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.InfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** What Bloom is doing. Body moves are graphicsLayer transforms; the arm follows armTarget. */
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

/** Arm joint angles in degrees. 0 = pointing straight down, positive = away from the body, 180 = straight up. */
private data class ArmAngles(val upper: Float, val fore: Float, val wrist: Float = 0f)

private val Rest = ArmAngles(10f, 4f)
private val Raised = ArmAngles(68f, 170f)    // waving height
private val Open = ArmAngles(45f, 115f)      // "here, look"
private val Explain = ArmAngles(30f, 125f)   // small talking gesture
private val OnChin = ArmAngles(-14f, -145f)  // thinking
private val Thumb = ArmAngles(40f, 160f)

private val HairUp = ArmAngles(148f, 203f)    // hand beside the hair, at ear height

/** Small, quiet things Bloom does now and then while she waits: fixing her hair, a soft smile. */
private enum class Idle { HairTuck, HairSmooth, SoftSmile }

private val IdleMoods = setOf(BloomMood.Wave, BloomMood.Talk, BloomMood.Present, BloomMood.Think, BloomMood.Nod, BloomMood.Wink, BloomMood.Float)

private class IdleState {
    var kind by mutableStateOf<Idle?>(null)
    var start = 0L
    var tilt by mutableFloatStateOf(0f)   // head tilt in degrees
    var lids by mutableFloatStateOf(0f)   // soft double blink
}

private fun idleSeconds(k: Idle) = when (k) { Idle.HairTuck -> 2.6f; Idle.HairSmooth -> 3.4f; Idle.SoftSmile -> 2.2f }

private fun idleArm(k: Idle, t: Float): ArmAngles = when (k) {
    Idle.HairTuck -> if (t in 0.2f..2.2f) HairUp.copy(wrist = 12f * sin((t - 0.2f) * 9f)) else Rest
    Idle.HairSmooth -> if (t in 0.2f..3.0f) HairUp.copy(fore = 203f - 10f * (0.5f + 0.5f * sin((t - 0.2f) * 4.2f)), wrist = 6f) else Rest
    Idle.SoftSmile -> Rest
}

private fun idleTilt(k: Idle, t: Float): Float = when (k) {
    Idle.HairTuck -> -3.5f * bump(t, 0.1f, 2.3f)
    Idle.HairSmooth -> -3f * bump(t, 0.1f, 3.2f)
    Idle.SoftSmile -> 4f * bump(t, 0.1f, 2f)
}

private fun idleLids(k: Idle, t: Float): Float = if (k == Idle.SoftSmile && (t in 0.9f..1.05f || t in 1.25f..1.4f)) 1f else 0f

private class Arm {
    var upper by mutableFloatStateOf(Rest.upper)
    var fore by mutableFloatStateOf(Rest.fore)
    var wrist by mutableFloatStateOf(0f)
}

/** What the arm does [t] seconds into a mood. One short gesture, then it drops and stays down. */
private fun armTarget(mood: BloomMood, t: Float): ArmAngles = when (mood) {
    BloomMood.Wave, BloomMood.Peek -> if (t in 0.3f..2.4f) Raised.copy(wrist = 18f * sin((t - 0.3f) * 12f)) else Rest
    BloomMood.Talk -> if (t in 0.3f..1.5f) Explain else Rest
    BloomMood.Present -> if (t in 0.25f..1.8f) Open else Rest
    BloomMood.Think -> if (t in 0.3f..2.6f) OnChin else Rest
    BloomMood.Nod, BloomMood.Wink -> if (t in 0.45f..1.6f) Thumb else Rest
    BloomMood.Cheer, BloomMood.Excited, BloomMood.Surprised -> if (t in 0.1f..1.3f) Raised else Rest
    BloomMood.Dance -> ArmAngles(35f + 20f * sin(t * 4.8f), 100f + 40f * sin(t * 4.8f - 0.6f))
    else -> Rest
}

/** Moves the arm toward its target each frame, so changing step or gesture never snaps. */
@Composable
private fun rememberArm(mood: BloomMood, idle: IdleState): Arm {
    val arm = remember { Arm() }
    LaunchedEffect(mood) {
        val start = withFrameNanos { it }
        var last = start
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            val k = idle.kind
            val to = if (k != null) idleArm(k, (now - idle.start) / 1e9f) else armTarget(mood, (now - start) / 1e9f)
            val tiltTo = if (k != null) idleTilt(k, (now - idle.start) / 1e9f) else 0f
            idle.tilt += (tiltTo - idle.tilt) * (1f - exp(-10f * dt))
            idle.lids = if (k != null) idleLids(k, (now - idle.start) / 1e9f) else 0f
            // The shoulder leads and the forearm follows a touch later.
            arm.upper += (to.upper - arm.upper) * (1f - exp(-9f * dt))
            arm.fore += (to.fore - arm.fore) * (1f - exp(-7f * dt))
            arm.wrist += (to.wrist - arm.wrist) * (1f - exp(-20f * dt))
        }
    }
    return arm
}

/** Sleeve, cuff and hand, drawn in the mascot's 240x240 viewport. Cut off at the bottom edge like the body. */
@Composable
private fun ArmLayer(arm: Arm) {
    val hand = painterResource(R.drawable.bloom_mascot_hand)
    Canvas(Modifier.fillMaxSize()) {
        val u = this.size.width / 240f
        fun from(o: Offset, degrees: Float, length: Float): Offset {
            val r = degrees * PI_F / 180f
            return Offset(o.x + sin(r) * length * u, o.y + cos(r) * length * u)
        }
        val shoulder = Offset(178f * u, 198f * u)
        val elbow = from(shoulder, arm.upper, 32f)
        val wrist = from(elbow, arm.fore, 44f)
        clipRect(-240f * u, -240f * u, 480f * u, 240f * u) {
            fun limb(a: Offset, b: Offset, color: Color, width: Float) =
                drawLine(color, a, b, width * u, StrokeCap.Round)
            val edge = Color(0xFF74A56C)
            val cloth = Color(0xFF8FBF86)
            limb(shoulder, elbow, edge, 27f); limb(elbow, wrist, edge, 23f)
            limb(shoulder, elbow, cloth, 23f); limb(elbow, wrist, cloth, 19f)
            // The hand art has its wrist at (207,148) with the fingers pointing up.
            val pivot = Offset(207f * u, 148f * u)
            translate(wrist.x - pivot.x, wrist.y - pivot.y) {
                rotate(180f - arm.fore + arm.wrist, pivot) { with(hand) { draw(this@Canvas.size) } }
            }
            limb(from(elbow, arm.fore, 38f), wrist, edge, 19f)
        }
    }
}

/**
 * Bloom, the BloomCode mascot. Vector base, blink lids and hand plus a jointed arm,
 * all in one 240x240 viewport. Static when Settings > animations is off.
 */
@Composable
fun BloomMascot(modifier: Modifier = Modifier, size: Dp = 160.dp, mood: BloomMood = BloomMood.Wave, calm: Boolean = false, talking: Boolean = false) {
    if (LocalSettings.current.animations) LiveMascot(modifier, size, mood, calm, talking)
    else MascotLayers(modifier, size, Pose(), remember { Arm() })
}

/** Where each moving part is right now. All lambdas are read inside graphicsLayer blocks only. */
private class Pose(
    val body: GraphicsLayerScope.() -> Unit = {},
    val lids: () -> Float = { 0f },    // extra eyelid closure 0..1 (on top of the natural blink)
    val wink: Boolean = false,         // lids close over the left eye only
)

private const val TAU = (2.0 * PI).toFloat()
private const val PI_F = PI.toFloat()

private fun ease(p: Float): Float { val x = p.coerceIn(0f, 1f); return x * x * (3f - 2f * x) }
/** 0 outside [start, start+width], a smooth 0..1..0 hump inside it. */
private fun bump(p: Float, start: Float, width: Float): Float = if (p < start || p > start + width) 0f else sin(PI_F * (p - start) / width)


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
private fun LiveMascot(modifier: Modifier, size: Dp, mood: BloomMood, calm: Boolean, talking: Boolean) {
    val clock = rememberInfiniteTransition(label = "bloom-mascot")
    val bob = clock.loop(3400, "bob")        // slow breathing
    val slow = clock.loop(2600, "slow")      // dance, float, present, sleepy
    val cycle = clock.loop(3200, "cycle")    // one-shot moves with a rest: twirl, flip, nod, shake, wink, surprised, peek
    val beat = clock.loop(1300, "beat")      // hops and heartbeat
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
        )
        BloomMood.Talk -> Pose(
            body = { val t = talk.value * TAU; translationY = sin(t) * 3f * density; rotationZ = sin(t * 0.5f) * 2.5f; scaleY = 1f + 0.018f * sin(t * 2f) },
        )
        BloomMood.Hop -> Pose(body = { hop(beat.value, 14f) })
        BloomMood.Cheer -> Pose(
            body = { hop(beat.value, 20f); rotationZ = sin(beat.value * TAU) * 5f },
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
            val nod = if (p < 0.4f) (1f - cos(TAU * 2f * (p / 0.4f))) / 2f else 0f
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
        )
        BloomMood.Laugh -> Pose(
            body = {
                val t = fast.value * TAU
                transformOrigin = TransformOrigin(0.5f, 1f)
                translationY = -abs(sin(t * 0.5f)) * 6f * density
                rotationZ = sin(t) * 3f
                scaleY = 1f + 0.03f * sin(t)
            },
            lids = { 0.6f },
        )
        BloomMood.Present -> Pose(
            body = { val t = slow.value * TAU; translationY = sin(bob.value * TAU) * 2f * density; rotationZ = -sin(t) * 2f },
        )
        BloomMood.Float -> Pose(
            body = {
                val t = slow.value * TAU
                translationY = sin(t) * 9f * density
                rotationZ = sin(t + 1.5f) * 4f
                scaleX = 1f + 0.015f * sin(t); scaleY = scaleX
            },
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
        )
        BloomMood.Excited -> Pose(
            body = {
                val t = fast.value * TAU
                translationY = -abs(sin(talk.value * PI_F)) * 9f * density
                rotationZ = sin(t) * 3f
                scaleY = 1f + 0.02f * sin(t * 2f)
            },
        )
    }
    // Runs 0..1 once each time the mood changes.
    val react = remember { Animatable(1f) }
    LaunchedEffect(mood) { react.snapTo(0f); react.animateTo(1f, tween(650, easing = LinearEasing)) }
    val calmPose = Pose(
        body = {
            val p = react.value
            val pop = bump(p, 0f, 0.6f)
            transformOrigin = TransformOrigin(0.5f, 1f)
            translationY = -pop * (if (mood == BloomMood.Wave || mood == BloomMood.Nod) 5f else 9f) * density
            scaleY = 1f + 0.012f * sin(bob.value * TAU) + 0.03f * pop - 0.05f * bump(p, 0.6f, 0.4f)
            scaleX = 1f - 0.02f * pop + 0.035f * bump(p, 0.6f, 0.4f)
            rotationZ = if (mood == BloomMood.Think) 5f * ease(p) else 0f
        },
        lids = { if (mood == BloomMood.Wink) bump(react.value, 0.35f, 0.6f).let { if (it > 0.2f) 1f else 0f } else 0f },
        wink = mood == BloomMood.Wink,
    )
    // Quiet idle moves (hair, soft smile) every so often, only in calm moods and never while she is speaking.
    val idle = remember { IdleState() }
    val speaking by rememberUpdatedState(talking)
    LaunchedEffect(mood) {
        if (mood !in IdleMoods) return@LaunchedEffect
        try {
            var wait = 5_500L
            while (true) {
                delay(wait); wait = (9_000L..14_000L).random()
                if (speaking) continue
                val k = Idle.values().random()
                idle.start = withFrameNanos { it }; idle.kind = k
                delay((idleSeconds(k) * 1000).toLong())
                idle.kind = null
            }
        } finally { idle.kind = null }
    }
    val base = if (calm) calmPose else pose
    val withIdle = Pose(
        body = { base.body(this); rotationZ += idle.tilt },
        lids = { max(base.lids(), idle.lids) },
        wink = base.wink,
    )
    // In calm mode (tour, welcome) the arm still gestures, such as waving hello, except for the big dance swing.
    MascotLayers(modifier, size, withIdle, rememberArm(if (calm && mood == BloomMood.Dance) BloomMood.Float else mood, idle), { blink.value }, talking)
}

@Composable
private fun MascotLayers(modifier: Modifier, size: Dp, pose: Pose, arm: Arm, blink: () -> Float = { 0f }, talking: Boolean = false) {
    Box(modifier.size(size).graphicsLayer(pose.body)) {
        Image(painterResource(R.drawable.bloom_mascot_base), "Bloom, the BloomCode mascot", Modifier.fillMaxSize())
        Mouth(talking)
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
        ArmLayer(arm)
    }
}

/** The mouth. A smile at rest; opens and closes like syllables while [talking]. */
@Composable
private fun Mouth(talking: Boolean) {
    var open by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(talking) {
        val start = withFrameNanos { it }
        while (talking) {
            val t = (withFrameNanos { it } - start) / 1e9f
            open = (0.65f * abs(sin(t * 12f)) + 0.35f * abs(sin(t * 19f + 1f))).coerceIn(0.05f, 1f)
        }
        open = 0f
    }
    Canvas(Modifier.fillMaxSize()) {
        val u = this.size.width / 240f
        val talk = talking
        val left = if (talk) 109f else 106.5f
        val top = if (talk) 134f - 3f * open else 137.5f
        val bottom = if (talk) 139f + 17f * open else 149f
        val lips = Path().apply {
            moveTo(left * u, 133f * u)
            quadraticBezierTo(120f * u, top * u, (240f - left) * u, 133f * u)
            quadraticBezierTo(120f * u, bottom * u, left * u, 133f * u)
            close()
        }
        drawPath(lips, Color(if (talk) 0xFF8E3A4A else 0xFFC4606F))
        if (!talk || open > 0.35f) {
            val y = (133f + bottom) / 2f
            drawOval(Color(0xFFFF8FA0), Offset(114.8f * u, (y - 3.5f) * u), Size(10.4f * u, 4f * u))
        }
        drawPath(lips, Color(0xFFC4606F), style = Stroke(2.6f * u, join = StrokeJoin.Round))
    }
}


/**
 * Bloom for empty spaces. She keeps to the mood that fits the screen, falls asleep if nobody touches her for a while,
 * and a tap wakes her with a playful move before she goes back to it.
 */
@Composable
fun BloomSpot(base: BloomMood, modifier: Modifier = Modifier, size: Dp = 120.dp) {
    var mood by remember(base) { mutableStateOf(base) }
    var pokes by remember { mutableIntStateOf(0) }
    var handled by remember { mutableIntStateOf(0) }
    LaunchedEffect(base, pokes) {
        if (pokes > handled) {
            handled = pokes
            mood = listOf(BloomMood.Surprised, BloomMood.Wink, BloomMood.Laugh, BloomMood.Twirl, BloomMood.Flip, BloomMood.Cheer).random()
            delay(3_200)
            mood = base
        }
        delay(45_000)
        mood = BloomMood.Sleepy
    }
    // Headroom for jumps and flips, so nothing is cut off or lands on the text below.
    Box(modifier.size(size + 28.dp, size + 28.dp), contentAlignment = Alignment.BottomCenter) {
        BloomMascot(Modifier.clickable(remember { MutableInteractionSource() }, null) { pokes++ }, size, mood)
    }
}

package com.heartlinmachado.sightline.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heartlinmachado.sightline.core.FormField
import com.heartlinmachado.sightline.core.Frame
import com.heartlinmachado.sightline.core.Listener
import com.heartlinmachado.sightline.core.RoadUserKind
import com.heartlinmachado.sightline.core.replaySoundLevels
import com.heartlinmachado.sightline.core.Replay
import com.heartlinmachado.sightline.core.Scenario
import com.heartlinmachado.sightline.core.Vec3
import com.heartlinmachado.sightline.core.buildReplay
import com.heartlinmachado.sightline.core.DASH_PANEL_WIDTH_M
import com.heartlinmachado.sightline.core.DriverView
import com.heartlinmachado.sightline.core.dashPanel
import com.heartlinmachado.sightline.core.driverViewFrom
import com.heartlinmachado.sightline.core.HiddenBy
import com.heartlinmachado.sightline.core.OtherView
import com.heartlinmachado.sightline.core.Verdict
import com.heartlinmachado.sightline.core.VerdictKind
import com.heartlinmachado.sightline.core.otherView
import com.heartlinmachado.sightline.core.replaceStreetObjects
import com.heartlinmachado.sightline.core.verdict
import com.heartlinmachado.sightline.core.toResult
import com.heartlinmachado.sightline.core.LeanHint
import com.heartlinmachado.sightline.core.indexAt
import com.heartlinmachado.sightline.core.Change
import com.heartlinmachado.sightline.core.Outcome
import com.heartlinmachado.sightline.core.outcome
import com.heartlinmachado.sightline.core.replayWith
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hmd.HMDTrackingData
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialRotateGesture
import com.pico.spatial.ui.foundation.geometry.RotationAxis3D
import kotlin.math.abs

private const val SPATIAL_DATA = "com.picovr.permission.SPATIAL_DATA"
private val PANEL_AT_TABLE = Vector3(0.45f, 1.52f, -1.35f)
private val PANEL_IN_SEAT = Vector3(0.45f, 1.78f, -1.35f)
private val STORY_AT_TABLE = Vector3(-0.62f, 1.62f, -1.35f)
/** A 520 dp panel is about this wide in the scene. */
private const val PANEL_WIDTH_M = 0.62

/** Where the user is watching from. */
enum class ViewMode(val label: String) {
    TABLE("Table"),
    DRIVER("Driver's seat"),
    OTHER("Their seat"),
}

/**
 * Fixed head position and heading captured when the user steps into a seat.
 * [lookOffset] turns the seat so the user starts out facing the other party
 * (compass radians to the right of the seat's direction of travel).
 */
private data class SeatAnchor(val head: Vector3, val headYaw: Double, val lookOffset: Double = 0.0)

private class SceneRefs {
    var anchor: Entity? = null
    var scene: JunctionScene? = null
    var content: com.pico.spatial.core.container.SpatialViewContent? = null
    /** Dark sphere around the head, faded in and out when switching seats. */
    var veil: Entity? = null
    var veilMat: com.pico.spatial.core.ecs.resource.UnlitMaterial? = null
    var panel: Entity? = null
    var story: Entity? = null
}


private fun listenerFor(mode: ViewMode): Listener = when (mode) {
    ViewMode.TABLE -> Listener.TABLE
    ViewMode.DRIVER -> Listener.DRIVER
    ViewMode.OTHER -> Listener.OTHER
}

@Composable
fun HomeStage() {
    val startCtx = androidx.compose.ui.platform.LocalContext.current
    // Open on the first bundled example (its saved answer, so it works offline), the same scene its
    // button builds, so the numbers match the README and the button.
    var scenario by remember { mutableStateOf(firstExampleScenario(startCtx) ?: Scenario()) }
    var summary by remember { mutableStateOf<String?>(null) }
    var assumed by remember { mutableStateOf<Set<FormField>>(emptySet()) }
    var autoStory by remember { mutableStateOf<String?>(null) }
    var autoVoice by remember { mutableStateOf<String?>(null) }
    var fromStory by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var storyText by remember { mutableStateOf("") }
    // The story as told, and the same story with one thing changed.
    val told: Replay? = remember(scenario) { buildReplay(scenario) }
    // What the replay as told shows, worked out in code from the frames.
    val verdict: Verdict? = remember(told) { told?.verdict() }
    val otherView: OtherView? = remember(told) { told?.otherView() }
    // How the verdict holds up across likely speeds when speeds were guessed; worked out off the UI thread.
    var sweep by remember { mutableStateOf<com.heartlinmachado.sightline.core.Sweep?>(null) }
    // When whether the car stopped was guessed: the verdict had it stopped, if that's a different answer.
    var ifStopped by remember { mutableStateOf<Verdict?>(null) }
    LaunchedEffect(scenario, assumed) {
        sweep = null
        ifStopped = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.heartlinmachado.sightline.core.stopCheck(scenario, FormField.CAR_STOP in assumed)
        }
        sweep = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.heartlinmachado.sightline.core.sweepVerdicts(
                scenario,
                guessCar = FormField.CAR_SPEED in assumed || scenario.carStop == com.heartlinmachado.sightline.core.CarStop.STOPPED,
                guessOther = FormField.OTHER_SPEED in assumed,
            )
        }
    }
    // Offer a lean only when a small one would really have shown them.
    val hint: LeanHint? = verdict?.lean?.takeIf { verdict.offerLean }
    var change by remember { mutableStateOf(Change.AS_TOLD) }
    LaunchedEffect(scenario) { change = Change.AS_TOLD }
    val replay: Replay? = remember(scenario, change, hint) {
        if (change == Change.AS_TOLD) told else replayWith(scenario, change, hint) ?: told
    }
    val toldOutcome = remember(told) { told?.outcome() }
    val outcome = remember(replay) { replay?.outcome() }
    var t by remember { mutableDoubleStateOf(0.0) }
    var playing by remember { mutableStateOf(true) }
    var mode by remember { mutableStateOf(ViewMode.TABLE) }
    var seat by remember { mutableStateOf<SeatAnchor?>(null) }
    var liveSees by remember { mutableDoubleStateOf(1.0) }
    var liveCause by remember { mutableStateOf<HiddenBy?>(null) }
    /** Enough of them in view, including head, shoulders or body, to count as "they appeared". */
    var liveRecognises by remember { mutableStateOf(true) }
    val refs = remember { SceneRefs() }
    var spot by remember { mutableStateOf(TableSpot.DEFAULT) }
    var searching by remember { mutableStateOf(false) }
    var searchTick by remember { mutableStateOf(0) }
    var sceneReady by remember { mutableStateOf(false) }
    // Seat switching fades to dark and back so the jump doesn't jolt.
    var fade by remember { mutableStateOf(0f) }
    var switching by remember { mutableStateOf(false) }
    // The driver's-seat moment for this replay's verdict.
    val momentVerdict = remember(replay) { replay?.verdict() }
    val hiddenIdx = momentVerdict?.momentIndex
    // Seat changes run in coroutines, so read the replay through these to never use a stale one.
    val replayNow by androidx.compose.runtime.rememberUpdatedState(replay)
    val momentNow by androidx.compose.runtime.rememberUpdatedState(hiddenIdx)
    var leanCm by remember { mutableStateOf(0) }
    var revealedCm by remember { mutableStateOf<Int?>(null) }
    // Debug only: a life-size close-up of the cyclist or walker for screenshots (sightline_debug CLOSE:n:t).
    var closeup by remember { mutableStateOf(false) }
    val reveal = remember { com.heartlinmachado.sightline.core.LeanReveal() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val hmd = remember { HMDTrackingProvider() }
    DisposableEffect(hmd) {
        hmd.start()
        onDispose { hmd.stop() }
    }

    // Debug builds log the lean the app suggests, so scripts/demo-lean.sh can make exactly that lean.
    LaunchedEffect(mode, hint) {
        if (!com.heartlinmachado.sightline.BuildConfig.DEBUG || mode != ViewMode.DRIVER) return@LaunchedEffect
        android.util.Log.i("SightlineLean", hint?.let { "hint ${it.direction.name} ${it.cm}" } ?: "hint none")
    }
    // ...and the share of the other person in view from the head as it changes, so the script's
    // filming option knows when the whole cyclist is clear of the pillar.
    val livePct = (liveSees * 100).toInt()
    LaunchedEffect(mode, livePct, leanCm) {
        if (!com.heartlinmachado.sightline.BuildConfig.DEBUG || mode != ViewMode.DRIVER) return@LaunchedEffect
        android.util.Log.i("SightlineLean", "live $livePct $leanCm")
    }

    // Debug aid: shifts only the computed head, not the camera (metres, scene axes). For real head
    // moves on the emulator use `pico-cli camera move` (scripts/demo-lean.sh).
    // adb shell settings put global sightline_lean 0.06,0,0
    var debugLean by remember { mutableStateOf<Vector3?>(null) }
    val leanCtx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        if (!com.heartlinmachado.sightline.BuildConfig.DEBUG) return@LaunchedEffect
        while (isActive) {
            debugLean = android.provider.Settings.Global.getString(leanCtx.contentResolver, "sightline_lean")
                ?.split(",")?.mapNotNull { it.trim().toFloatOrNull() }?.takeIf { it.size == 3 }
                ?.let { Vector3(it[0], it[1], it[2]) }
            kotlinx.coroutines.delay(500)
        }
    }

    fun headInAnchor(): Pair<Vector3, Double>? {
        val anchor = refs.anchor ?: return null
        val data = hmd.latestData as HMDTrackingData? ?: return null
        val raw = anchor.convertPositionFrom(data.hmdPose.position, null)
        val pos = debugLean?.let { Vector3(raw.x + it.x, raw.y + it.y, raw.z + it.z) } ?: raw
        val rot = anchor.convertRotationFrom(data.hmdPose.rotation, null)
        return pos to yawOf(rot)
    }

    val ctx = androidx.compose.ui.platform.LocalContext.current
    val sounds = remember { Sounds(ctx) }
    // The looping replay sounds on the car and the figures, made once the scene exists.
    var replayAudio by remember { mutableStateOf<ReplayAudio?>(null) }
    DisposableEffect(sounds) { onDispose { sounds.release(); replayAudio?.release() } }
    var soundOn by remember { mutableStateOf(sounds.on) }
    // The chime plays once, when a lean first shows them.
    LaunchedEffect(revealedCm) { if (revealedCm != null) sounds.reveal() }
    LaunchedEffect(Unit) { searchTick++ }
    LaunchedEffect(searchTick) {
        if (searchTick == 0) return@LaunchedEffect
        fun granted() = androidx.core.content.ContextCompat.checkSelfPermission(ctx, SPATIAL_DATA) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted()) {
            (ctx as? android.app.Activity)?.requestPermissions(arrayOf(SPATIAL_DATA), 7)
            // The answer arrives in the activity; wait for it here, up to half a minute.
            repeat(60) { if (!granted()) kotlinx.coroutines.delay(500) }
        }
        android.util.Log.i("SightlineTable", "SPATIAL_DATA granted=${granted()}")
        if (!granted()) return@LaunchedEffect
        searching = true
        // Wait until the scene exists so positions can be converted into its frame.
        while (refs.anchor == null) kotlinx.coroutines.delay(100)
        val anchor = refs.anchor!!
        val found = findTableSpot(
            toLocal = { anchor.convertPositionFrom(it, null) },
            head = { headInAnchor()?.first },
            // Debug aid: adb shell settings put global sightline_reach 8 (the emulator's tables are far away).
            reach = android.provider.Settings.Global.getString(ctx.contentResolver, "sightline_reach")
                ?.toFloatOrNull()?.takeIf { com.heartlinmachado.sightline.BuildConfig.DEBUG } ?: REACH_M,
        )
        if (found != null) spot = found
        searching = false
    }
    DisposableEffect(Unit) { onDispose { stopTableSearch() } }

    fun goToHiddenMoment() {
        val r = replayNow ?: return
        val i = momentNow ?: return
        t = r.frames[i].t
        playing = false
        reveal.reset(); revealedCm = null
    }

    fun switchSeat(m: ViewMode) {
        mode = m
        reveal.reset(); revealedCm = null
        // In a seat the dashboard would hide the lower half of the panel, so lift it.
        refs.panel?.components?.get(TransformComponent::class.java)
            ?.setPosition(if (m == ViewMode.TABLE) PANEL_AT_TABLE else PANEL_IN_SEAT)
        if (m == ViewMode.TABLE) { seat = null; return }
        if (m == ViewMode.DRIVER) goToHiddenMoment()
        val (head, yaw) = headInAnchor() ?: (Vector3(0f, 1.6f, 0f) to 0.0)
        // The driver faces the road; the cyclist starts out looking at the car.
        val offset = replayNow?.let { r ->
            val f = frameAt(r, t)
            if (m == ViewMode.OTHER) -Math.toRadians(f.other.bearingLeftDeg(f.car.position)) else 0.0
        } ?: 0.0
        seat = SeatAnchor(head, yaw, offset)
    }

    // In the driver's seat the control panel sits low over the dashboard, the same for every story:
    // under the line of sight over the dashboard, so it never covers the road (DashPanelTest).
    LaunchedEffect(mode, seat, replay) {
        val panelT = refs.panel?.components?.get(TransformComponent::class.java) ?: return@LaunchedEffect
        // In the driver's seat only the control panel shows: the story and the "understood" details
        // would sit in the windows. They come back at the table and in the other seat.
        refs.story?.enabled = mode != ViewMode.DRIVER
        val storyT = refs.story?.components?.get(TransformComponent::class.java) ?: return@LaunchedEffect
        val s = seat
        val sc = replay?.scenario
        if (mode == ViewMode.DRIVER && s != null && sc != null) {
            val dash = sc.cab.dashPanel()
            val rel = dash.centre - sc.cab.driverEye
            val yaw = s.headYaw
            val fwd = Vector3(-kotlin.math.sin(yaw).toFloat(), 0f, -kotlin.math.cos(yaw).toFloat())
            val right = Vector3(kotlin.math.cos(yaw).toFloat(), 0f, -kotlin.math.sin(yaw).toFloat())
            panelT.setPosition(Vector3(
                s.head.x + right.x * rel.x.toFloat() + fwd.x * rel.z.toFloat(),
                s.head.y + rel.y.toFloat(),
                s.head.z + right.z * rel.x.toFloat() + fwd.z * rel.z.toFloat(),
            ))
            // Face the driver: the panel's top leans away by the angle the eye looks down at it.
            val c = kotlin.math.cos(dash.tiltRad).toFloat()
            val sn = kotlin.math.sin(dash.tiltRad).toFloat()
            val up = Vector3(fwd.x * sn, c, fwd.z * sn)
            val normal = Vector3(right.y * up.z - right.z * up.y, right.z * up.x - right.x * up.z, right.x * up.y - right.y * up.x)
            panelT.setQuaternion(quatFromBasis(right, up, normal))
            panelT.setScaleVector(Vector3((DASH_PANEL_WIDTH_M / PANEL_WIDTH_M).toFloat()))
        } else {
            panelT.setPosition(if (mode == ViewMode.TABLE) PANEL_AT_TABLE else PANEL_IN_SEAT)
            panelT.setQuaternion(yawQuat(-0.5))
            panelT.setScaleVector(Vector3(1f))
            storyT.setPosition(STORY_AT_TABLE)
            storyT.setQuaternion(yawQuat(0.5))
        }
    }

    /** Fade to dark, move, fade back. Debug builds can slow it: settings put global sightline_fade_ms 3000. */
    fun enter(m: ViewMode) {
        if (switching) return
        val total = android.provider.Settings.Global.getString(ctx.contentResolver, "sightline_fade_ms")
            ?.toLongOrNull()?.takeIf { com.heartlinmachado.sightline.BuildConfig.DEBUG } ?: 450L
        val outMs = total * 4 / 9
        val inMs = total - outMs
        switching = true
        sounds.seatChange()
        scope.launch {
            val start = System.nanoTime()
            while (true) {
                val ms = (System.nanoTime() - start) / 1_000_000
                fade = (ms.toFloat() / outMs).coerceAtMost(1f)
                if (fade >= 1f) break
                kotlinx.coroutines.delay(16)
            }
            switchSeat(m)
            kotlinx.coroutines.delay(50)
            val back = System.nanoTime()
            while (true) {
                val ms = (System.nanoTime() - back) / 1_000_000
                fade = (1f - ms.toFloat() / inMs).coerceAtLeast(0f)
                if (fade <= 0f) break
                kotlinx.coroutines.delay(16)
            }
            switching = false
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        // Debug aid for screenshots: adb shell settings put global sightline_debug DRIVER:3.5
        val dbg = android.provider.Settings.Global.getString(context.contentResolver, "sightline_debug")
        if (com.heartlinmachado.sightline.BuildConfig.DEBUG && dbg != null) {
            val parts = dbg.split(":")
            kotlinx.coroutines.delay(1500)
            if (parts[0] == "STORY") {
                // STORY:n sends bundled example n; STORY:n:edit adds a word so it goes to the relay instead.
                val ex = loadExamples(context)
                if (ex.isNotEmpty()) {
                    val story = ex[(parts.getOrNull(1)?.toIntOrNull() ?: 0) % ex.size].story
                    autoStory = if (parts.getOrNull(2) == "edit") "$story Scary." else story
                    ViewMode.values().firstOrNull { it.name == parts.getOrNull(3) }?.let { m ->
                        kotlinx.coroutines.delay(2500); enter(m)
                        parts.getOrNull(4)?.toDoubleOrNull()?.let { t = it; playing = false }
                    }
                }
                return@LaunchedEffect
            }
            if (parts[0] == "FORM") {
                // Debug: load a filled-in form from `settings put global sightline_form '{...}'`, then optionally a seat.
                val json = android.provider.Settings.Global.getString(context.contentResolver, "sightline_form")
                val r = runCatching { com.heartlinmachado.sightline.core.StoryForm.fromJson(json).toResult() }.getOrNull()
                if (r is com.heartlinmachado.sightline.core.StoryResult.Ready) {
                    scenario = r.scenario; summary = r.summary.ifBlank { null }; assumed = r.assumed
                    fromStory = true; showDetails = true; t = 0.0; playing = true
                    kotlinx.coroutines.delay(300)
                    ViewMode.values().firstOrNull { it.name == parts.getOrNull(1) }?.let { enter(it) }
                    parts.getOrNull(2)?.toDoubleOrNull()?.let { t = it; playing = false }
                }
                return@LaunchedEffect
            }
            if (parts[0] == "CLOSE") {
                val ex = loadExamples(context)
                if (ex.isNotEmpty()) autoStory = ex[(parts.getOrNull(1)?.toIntOrNull() ?: 0) % ex.size].story
                kotlinx.coroutines.delay(3000)
                closeup = true
                t = parts.getOrNull(2)?.toDoubleOrNull() ?: 1.0
                playing = false
                return@LaunchedEffect
            }
            if (parts[0] == "VOICE") { autoVoice = parts.getOrNull(1) ?: "/data/local/tmp/story.pcm"; return@LaunchedEffect }
            parts.getOrNull(1)?.toDoubleOrNull()?.let { t = it; playing = false }
            ViewMode.values().firstOrNull { it.name == parts[0] }?.let { enter(it) }
        }
    }

    // Debug only, for the sound checks: press the seat, Play, Pause or Sound buttons while running.
    // adb shell settings put global sightline_ctl 7:DRIVER (the number just has to change each time;
    // commands TABLE, DRIVER, OTHER, PLAY, PAUSE, SOUND_ON, SOUND_OFF).
    LaunchedEffect(Unit) {
        if (!com.heartlinmachado.sightline.BuildConfig.DEBUG) return@LaunchedEffect
        var lastCtl = android.provider.Settings.Global.getString(context.contentResolver, "sightline_ctl")
        while (isActive) {
            kotlinx.coroutines.delay(200)
            val v = android.provider.Settings.Global.getString(context.contentResolver, "sightline_ctl")
            if (v == null || v == lastCtl) continue
            lastCtl = v
            val cmd = v.substringAfter(':')
            when (cmd) {
                "PLAY" -> {
                    replayNow?.let { r -> if (t >= r.frames.last().t) t = 0.0 }
                    playing = true; reveal.reset(); revealedCm = null
                }
                "PAUSE" -> playing = false
                "SOUND_ON", "SOUND_OFF" -> { soundOn = cmd == "SOUND_ON"; sounds.on = soundOn }
                else -> ViewMode.values().firstOrNull { it.name == cmd }?.let { enter(it) }
            }
            android.util.Log.i("SightlineAudio", "ctl $cmd")
        }
    }

    LaunchedEffect(scenario.other) { refs.scene?.kind = scenario.other }
    LaunchedEffect(sceneReady) {
        val scene = refs.scene
        if (sceneReady && scene != null && replayAudio == null) replayAudio = ReplayAudio(ctx, scene)
    }
    // Only when the seat, play state, mute or road user changes, never per frame, and never from
    // what is visible.
    LaunchedEffect(replayAudio, mode, playing, soundOn, scenario.other) {
        replayAudio?.apply(replaySoundLevels(listenerFor(mode), playing, !soundOn), scenario.other)
    }
    // Taking the headset off or the headset sleeping pauses the activity: pause the replay so the loops stop,
    // and start the frame clock again on resume so the time away is not counted.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val restartFrameClock = remember { booleanArrayOf(false) }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> {
                    playing = false
                    android.util.Log.i("SightlineLife", "paused, replay paused at t=${"%.2f".format(t)}")
                }
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    restartFrameClock[0] = true
                    android.util.Log.i("SightlineLife", "resumed at t=${"%.2f".format(t)} playing=$playing")
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(scenario.streetObjects, sceneReady) { refs.scene?.setStreetObjects(scenario.streetObjects) }
    LaunchedEffect(scenario.carStop, sceneReady) {
        refs.scene?.driverStop = com.heartlinmachado.sightline.core.FourWayStop.driverHasStopLine(scenario.carStop)
    }

    // Per-frame: advance time, move the world, work out what the driver sees right now.
    // Debug builds log frame times per view: the gaps between withFrameNanos calls.
    val frameGaps = remember { mutableMapOf<ViewMode, com.heartlinmachado.sightline.core.FrameGaps>() }
    var lastGapLog by remember { mutableStateOf(0L) }
    LaunchedEffect(replay) {
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (restartFrameClock[0]) { restartFrameClock[0] = false; last = 0L }
                val dt = if (last == 0L) 0.0 else (now - last) / 1e9
                if (com.heartlinmachado.sightline.BuildConfig.DEBUG && last != 0L && !switching) {
                    frameGaps.getOrPut(mode) { com.heartlinmachado.sightline.core.FrameGaps() }.addNanos(now - last)
                    if (now - lastGapLog > 5_000_000_000L) {
                        lastGapLog = now
                        for ((m, g) in frameGaps) android.util.Log.i(
                            "SightlineFrames",
                            "$m n=${g.count} median=${"%.2f".format(g.percentileMs(50.0))}ms p95=${"%.2f".format(g.percentileMs(95.0))}ms",
                        )
                    }
                }
                last = now
                val r = replay ?: return@withFrameNanos
                val endT = r.frames.last().t
                if (playing) {
                    t += dt
                    if (t >= endT) { t = endT; playing = false }
                }
                val f = frameAt(r, t)
                val scene = refs.scene ?: return@withFrameNanos
                scene.grabPad.enabled = mode == ViewMode.TABLE
                val before = liveRecognises
                val i = r.indexAt(t)
                val highlight = mode == ViewMode.DRIVER && !playing && momentVerdict?.kind == VerdictKind.IN_VIEW && i == hiddenIdx
                val look = if (closeup && mode == ViewMode.TABLE) applyCloseup(scene, f) { headInAnchor() }
                else applyView(scene, r.scenario, f, mode, seat, spot, highlight) { headInAnchor() }
                // Distance for the replay sounds, from the eye of whoever's seat this is (life size in
                // the seats, so core metres are scene metres). The table is silent, so it's skipped.
                if (mode != ViewMode.TABLE) {
                    val ear = if (mode == ViewMode.DRIVER) f.driverEye
                    else f.other.toWorld(Vec3(0.0, r.scenario.other.eyeHeight, 0.0))
                    replayAudio?.setDistances(
                        (ear - f.other.position).length.toFloat(),
                        (ear - f.car.position).length.toFloat(),
                    )
                }
                liveSees = look.seen
                liveCause = look.hiddenBy
                liveRecognises = look.recognisable
                val head = headInAnchor()?.first
                refs.veil?.let { v ->
                    v.enabled = fade > 0.001f
                    refs.veilMat?.setOpacity(fade)
                    head?.let { h -> v.components[TransformComponent::class.java]?.setPosition(h) }
                }
                val s = seat
                if (mode == ViewMode.DRIVER && s != null && head != null) {
                    val dx = head.x - s.head.x
                    val dy = head.y - s.head.y
                    val dz = head.z - s.head.z
                    leanCm = kotlin.math.round(kotlin.math.sqrt(dx * dx + dy * dy + dz * dz) * 100).toInt()
                    // They came into view because the user leaned, not because time moved on.
                    revealedCm = reveal.update(playing, leanCm, before, liveRecognises)
                } else leanCm = 0
            }
        }
    }

    /** A drag step arrives in view units; convert it to metres in the scene. */
    fun dragToScene(v: com.pico.spatial.ui.foundation.gesture.SpatialDragValue): Vector3? {
        val c = refs.content ?: return null
        val g = com.pico.spatial.core.ecs.ViewCoordinateSpace.Global
        val d = v.dragAmount
        val p1 = c.convertPosition(Vector3(d.x, d.y, d.z), g, c.localSpatialCoordinateSpace)
        val p0 = c.convertPosition(Vector3(0f), g, c.localSpatialCoordinateSpace)
        return Vector3(p1.x - p0.x, p1.y - p0.y, p1.z - p0.z)
    }
    var dragStartPos by remember { mutableStateOf<Vector3?>(null) }
    var twistTotal by remember { mutableDoubleStateOf(0.0) }
    SpatialView(
        modifier = Modifier.pointerInput(sceneReady) {
            val pad = refs.scene?.grabPad ?: return@pointerInput
            detectSpatialDragGesture(
                context = context,
                targetedToEntity = TargetEntity.hit(pad),
                onDragStart = { _, v ->
                    android.util.Log.i("SightlineTable", "drag start kind=${v.interactionKind}")
                    dragStartPos = spot.position
                },
                onDragEnd = {
                    val from = dragStartPos
                    android.util.Log.i("SightlineTable", "drag end from=$from to=${spot.position}")
                    if (from != null && movedEnough(from, spot.position)) spot = spot.movedTo(spot.position)
                    dragStartPos = null
                },
                onDragCancel = { dragStartPos = null },
                onDrag = { v ->
                    if (dragStartPos == null || mode != ViewMode.TABLE) return@detectSpatialDragGesture
                    val d = dragToScene(v) ?: return@detectSpatialDragGesture
                    // On a real surface the model slides along it; floating, it moves freely.
                    val onSurface = spot.onSurface
                    val p = spot.position
                    spot = spot.copy(position = Vector3(p.x + d.x, if (onSurface) p.y else p.y + d.y, p.z + d.z))
                },
            )
        }.pointerInput(sceneReady) {
            // Two hands twisting the pad turn the model about the vertical. The rotate detector
            // only starts with two hands down, so it leaves one-hand drags to the detector above.
            // Debug builds only until it has been tried on a headset.
            if (!com.heartlinmachado.sightline.BuildConfig.TWO_HAND_TWIST) return@pointerInput
            val pad = refs.scene?.grabPad ?: return@pointerInput
            detectSpatialRotateGesture(
                context = context,
                targetedToEntity = TargetEntity.hit(pad),
                constraintsRotationAxis = RotationAxis3D.Y,
                onRotateStart = {
                    android.util.Log.i("SightlineTable", "twist start mode=$mode yaw=${spot.yaw}")
                    twistTotal = 0.0
                },
                onRotateEnd = {
                    android.util.Log.i("SightlineTable", "twist end total=$twistTotal yaw=${spot.yaw}")
                    if (abs(twistTotal) > Math.toRadians(2.0)) spot = spot.turnSettled()
                    twistTotal = 0.0
                },
                onRotateCancel = { twistTotal = 0.0 },
                onRotate = { v ->
                    if (mode != ViewMode.TABLE) {
                        android.util.Log.i("SightlineTable", "twist ignored mode=$mode")
                        return@detectSpatialRotateGesture
                    }
                    // This update's turn about the vertical, read from the quaternion so its sign is right.
                    val q = v.rotation.toQuaternion()
                    var d = 2 * kotlin.math.atan2(q.y.toDouble(), q.w.toDouble())
                    if (d > Math.PI) d -= 2 * Math.PI else if (d < -Math.PI) d += 2 * Math.PI
                    android.util.Log.d("SightlineTable", "twist step deg=${v.rotation.degree} d=$d")
                    twistTotal += d
                    spot = spot.turnedBy(d)
                },
            )
        },
        initial = { content, attachments ->
            val anchor = Entity()
            val scene = JunctionScene(scenario.cab, scenario.other)
            anchor.addChild(scene.root)
            if (com.heartlinmachado.sightline.BuildConfig.DEBUG) {
                android.provider.Settings.Global.getString(context.contentResolver, "sightline_lightprobe")
                    ?.takeIf { it.isNotBlank() && it != "0" }?.let { spec ->
                        // Attached after launch: loading on the main thread during start-up trips the 5 s ANR limit.
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ LightingProbe.attach(context, scene, spec) }, 4000)
                    }
            }
            content.addEntity(anchor)
            val veilMat = com.pico.spatial.core.ecs.resource.UnlitMaterial.create(
                com.pico.spatial.core.ecs.resource.BlendingMode.TRANSPARENT,
            ).apply {
                setBaseColor(com.pico.spatial.core.math.Color4(0.02f, 0.02f, 0.03f, 1f))
                setOpacity(0f)
                setCullingMode(com.pico.spatial.core.ecs.resource.MaterialCullingMode.NONE)
                setDepthTest(false)
                setDepthWrite(false)
            }
            val veil = com.pico.spatial.core.ecs.ModelEntity(
                com.pico.spatial.core.ecs.resource.MeshResource.createSphere(radius = 0.3f), veilMat,
            ).apply { enabled = false }
            anchor.addChild(veil)
            refs.veil = veil
            refs.veilMat = veilMat
            refs.anchor = anchor
            refs.scene = scene
            refs.content = content
            sceneReady = true
            attachments.entity(id = "panel")?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(PANEL_AT_TABLE)
                    setQuaternion(yawQuat(-0.5))
                }
                anchor.addChild(this)
                refs.panel = this
            }
            attachments.entity(id = "story")?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(STORY_AT_TABLE)
                    setQuaternion(yawQuat(0.5))
                }
                anchor.addChild(this)
                refs.story = this
            }
        },
        attachments = {
            AttachmentPanel(id = "story") {
                if (showDetails) {
                    SceneEditor(
                        fromStory = fromStory,
                        scenario = scenario,
                        assumed = assumed,
                        crosses = replay != null,
                        onEdit = { edited, f ->
                            // Street objects are placed again when the paths change, so they stay clear of both.
                            val sc = if (edited.yourMovement != scenario.yourMovement || edited.otherApproach != scenario.otherApproach)
                                edited.replaceStreetObjects() else edited
                            if (sc != scenario) { scenario = sc; t = 0.0; playing = true; if (mode != ViewMode.TABLE) enter(ViewMode.TABLE) }
                            assumed = assumed - f
                        },
                        onConfirmAll = { assumed = emptySet() },
                        onBack = { showDetails = false },
                    )
                } else {
                    StoryPanel(
                        story = storyText,
                        onStory = { storyText = it },
                        autoStory = autoStory,
                        autoVoiceFile = autoVoice,
                        onShowDetails = { showDetails = true },
                        onScene = { r ->
                            scenario = r.scenario
                            summary = r.summary.ifBlank { null }
                            assumed = r.assumed
                            fromStory = true
                            showDetails = true
                            autoStory = null
                            t = 0.0
                            playing = true
                            enter(ViewMode.TABLE)
                        },
                    )
                }
            }
            AttachmentPanel(id = "panel") {
                ControlPanel(
                    replay = replay,
                    t = t,
                    playing = playing,
                    mode = mode,
                    liveSees = liveSees,
                    liveCause = liveCause,
                    liveRecognises = liveRecognises,
                    verdict = verdict,
                    sweep = sweep,
                    ifStopped = ifStopped,
                    momentKind = momentVerdict?.kind,
                    otherView = otherView,
                    kind = scenario.other,
                    summary = summary,
                    spotSource = spot.source,
                    searching = searching,
                    onFindTable = { searchTick++ },
                    onMode = { enter(it) },
                    onPlay = {
                        if (replay != null && t >= replay.frames.last().t) t = 0.0
                        playing = !playing
                        reveal.reset(); revealedCm = null
                    },
                    onRestart = { t = 0.0; playing = true; reveal.reset(); revealedCm = null },
                    onScrub = { t = it.toDouble(); playing = false; reveal.reset(); revealedCm = null },
                    atHiddenMoment = hiddenIdx != null && replay != null && !playing &&
                        kotlin.math.abs(t - replay.frames[hiddenIdx].t) < 1e-6,
                    hasHiddenMoment = hiddenIdx != null,
                    leanCm = leanCm,
                    revealedCm = revealedCm,
                    hint = hint,
                    onHiddenMoment = { goToHiddenMoment() },
                    change = change,
                    toldOutcome = toldOutcome,
                    outcome = outcome,
                    soundOn = soundOn,
                    onSound = { soundOn = !soundOn; sounds.on = soundOn },
                    onChange = { c -> if (c != change) { change = c; t = 0.0; playing = true; reveal.reset(); revealedCm = null } },
                )
            }
        },
    )
}

private fun frameAt(r: Replay, t: Double): Frame {
    return r.frames[r.indexAt(t)]
}

/** Debug only: stand 3.2 m to the left of the cyclist or walker, life size, facing them. */
private fun applyCloseup(scene: JunctionScene, f: Frame, head: () -> Pair<Vector3, Double>?): DriverView {
    val (h, yaw) = head() ?: (Vector3(0f, 1.6f, 0f) to 0.0)
    val eyeCore = f.other.toWorld(Vec3(-3.2, 1.5, 0.4))
    val d = f.other.position - eyeCore
    val psi = yaw - headingToYaw(kotlin.math.atan2(d.x, d.z))
    val e = rotateY(eyeCore.toScene(), psi)
    scene.root.components[TransformComponent::class.java]?.apply {
        setPosition(Vector3(h.x - e.x, h.y - e.y, h.z - e.z))
        setQuaternion(yawQuat(psi))
        setScaleVector(Vector3(1f))
    }
    scene.showFar = true
    scene.show(f, f.driverEye, f.driverSees)
    return DriverView(f.driverSees, f.hiddenBy, f.driverSeesUpper)
}

/**
 * Places the junction for the current view and returns how much of the other road user
 * the driver can see. In the driver's seat the real head position is the driver's eye, so
 * leaning in the headset changes the answer.
 */
private fun applyView(
    scene: JunctionScene,
    sc: Scenario,
    f: Frame,
    mode: ViewMode,
    seat: SeatAnchor?,
    spot: TableSpot,
    highlight: Boolean,
    head: () -> Pair<Vector3, Double>?,
): DriverView {
    when (mode) {
        ViewMode.TABLE -> {
            scene.showFar = false
            scene.root.components[TransformComponent::class.java]?.apply {
                setPosition(spot.position)
                setQuaternion(yawQuat(spot.yaw))
                setScaleVector(Vector3(spot.scale))
            }
            scene.show(f, f.driverEye, f.driverSees)
            return DriverView(f.driverSees, f.hiddenBy, f.driverSeesUpper)
        }
        ViewMode.DRIVER, ViewMode.OTHER -> {
            scene.showFar = true
            val s = seat ?: return DriverView(f.driverSees, f.hiddenBy, f.driverSeesUpper)
            val pose = if (mode == ViewMode.DRIVER) f.car else f.other
            val eyeCore = if (mode == ViewMode.DRIVER) f.driverEye
            else f.other.toWorld(Vec3(0.0, sc.other.eyeHeight, 0.0))
            val psi = s.headYaw - headingToYaw(pose.yaw + s.lookOffset)
            val rotatedEye = rotateY(eyeCore.toScene(), psi)
            val pos = Vector3(s.head.x - rotatedEye.x, s.head.y - rotatedEye.y, s.head.z - rotatedEye.z)
            scene.root.components[TransformComponent::class.java]?.apply {
                setPosition(pos)
                setQuaternion(yawQuat(psi))
                setScaleVector(Vector3(1f))
            }
            if (mode == ViewMode.OTHER) {
                scene.show(f, f.driverEye, f.driverSees, inOtherSeat = true)
                return DriverView(f.driverSees, f.hiddenBy, f.driverSeesUpper)
            }
            // Where the user's eyes really are, in junction coordinates.
            val live = head()?.first ?: s.head
            val local = rotateY(Vector3(live.x - pos.x, live.y - pos.y, live.z - pos.z), -psi)
            val eye = local.toCore()
            val look = driverViewFrom(sc, f.car, f.other, eye)
            scene.show(f, eye, look.seen, inDriverSeat = true, highlight = highlight)
            return look
        }
    }
}

@Composable
private fun ControlPanel(
    replay: Replay?,
    t: Double,
    playing: Boolean,
    mode: ViewMode,
    liveSees: Double,
    liveCause: HiddenBy?,
    liveRecognises: Boolean,
    verdict: Verdict?,
    sweep: com.heartlinmachado.sightline.core.Sweep?,
    ifStopped: Verdict?,
    momentKind: VerdictKind?,
    otherView: OtherView?,
    kind: RoadUserKind,
    summary: String?,
    spotSource: TableSpot.Source,
    searching: Boolean,
    onFindTable: () -> Unit,
    onMode: (ViewMode) -> Unit,
    onPlay: () -> Unit,
    onRestart: () -> Unit,
    onScrub: (Float) -> Unit,
    atHiddenMoment: Boolean,
    hasHiddenMoment: Boolean,
    leanCm: Int,
    revealedCm: Int?,
    hint: LeanHint?,
    onHiddenMoment: () -> Unit,
    change: Change,
    toldOutcome: Outcome?,
    outcome: Outcome?,
    soundOn: Boolean,
    onSound: () -> Unit,
    onChange: (Change) -> Unit,
) {
    Column(
        modifier = Modifier.width(520.dp).background(PanelColor, RoundedCornerShape(28.dp)).padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val placement = when {
            searching -> "Looking for a table in your room…"
            spotSource == TableSpot.Source.TABLE -> "On your table. Pinch and drag it to move it."
            spotSource == TableSpot.Source.SURFACE -> "On a flat surface in your room. Pinch and drag it to move it."
            spotSource == TableSpot.Source.MOVED -> "Moved. Pinch and drag it again any time."
            else -> "No table found, so it's floating in front of you. Pinch and drag it to move it."
        }
        val who = if (kind == RoadUserKind.PEDESTRIAN) "the person on foot" else "the cyclist"
        Text(summary ?: "Example: a cyclist from your left at a crossroads", fontSize = 22.sp)
        // Kept near the top so a long panel can never push it out of sight.
        Text("Estimated from your description. Not a record of what happened or of who was at fault.", fontSize = 14.sp)

        if (replay == null) {
            Text("These two paths never cross, so there is nothing to replay. Change the details on the left.")
            return@Column
        }
        val end = replay.frames.last().t
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in ViewMode.values()) {
                val label = if (m == ViewMode.OTHER) {
                    if (kind == RoadUserKind.PEDESTRIAN) "Walker's view" else "Cyclist's seat"
                } else m.label
                Button(onClick = { onMode(m) }) { Text(if (m == mode) "• $label" else label) }
            }
        }
        // In the driver's seat the lean comes first: the lower part of this panel can sit behind the dashboard.
        if (mode == ViewMode.TABLE && verdict != null) VerdictBox(verdict, sweep, ifStopped, who)
        if (mode == ViewMode.DRIVER) MomentBox(momentKind, verdict, who, atHiddenMoment, hasHiddenMoment, leanCm, revealedCm, liveRecognises, hint, replay?.let { it.frames.last().t + it.stopShortBy - t }, onHiddenMoment)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPlay) { Text(if (playing) "Pause" else "Play") }
            Button(onClick = onRestart) { Text("Replay") }
            Button(onClick = onSound) { Text(if (soundOn) "Sound on" else "Sound off") }
        }
        Text(
            if (change == Change.WAIT) "%.1f s before they reached your path".format(end + replay.stopShortBy - t)
            else "%.1f s before you would have met".format(end + replay.stopShortBy - t),
        )
        Slider(
            value = t.toFloat(),
            onValueChange = onScrub,
            valueRange = 0f..end.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )
        val pct = (liveSees * 100).toInt()
        // At the table the headline already says what was hidden; the live percentage is for the seats.
        if (mode == ViewMode.DRIVER) Text(
            if (liveSees < Replay.HIDDEN_BELOW && liveCause != null) "You can see $pct% of $who: hidden by ${causeLabel(liveCause)}"
            else "You can see $pct% of $who",
            fontSize = 20.sp,
        )
        if (mode == ViewMode.OTHER && otherView != null) {
            Text(otherViewText(otherView, who), fontSize = 18.sp)
            Text("Having a clear view doesn't mean they looked. The app can't know that.", fontSize = 15.sp)
        }
        if (mode == ViewMode.TABLE) ChangeBox(who, change, hint, toldOutcome, outcome, onChange)
        if (mode == ViewMode.TABLE) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(placement, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (!searching && spotSource != TableSpot.Source.TABLE) Button(onClick = onFindTable) { Text("Find my table") }
        }
    }
}


/** The driver's-seat moment, different for each verdict. */
@Composable
private fun MomentBox(
    kind: VerdictKind?,
    verdict: Verdict?,
    who: String,
    atMoment: Boolean,
    hasMoment: Boolean,
    leanCm: Int,
    revealedCm: Int?,
    inViewNow: Boolean,
    hint: LeanHint?,
    /** Seconds from now to the meeting moment. */
    toMeet: Double?,
    onMoment: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().background(LeanColor, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val part = verdict?.part?.label ?: "the car"
        val thing = verdict?.objectType?.label ?: "something on the street"
        when (kind) {
            null -> Text("Nothing to pause on in this replay.")
            VerdictKind.HIDDEN_BY_CAR -> when {
                revealedCm != null -> {
                    Text(
                        if (inViewNow) com.heartlinmachado.sightline.core.leanRevealText(revealedCm)
                        else com.heartlinmachado.sightline.core.leanRevealText(revealedCm) + " Lean again to look.",
                        fontSize = 22.sp,
                    )
                    if (hint != null) Text("From the usual seat, about ${hint.cm} cm ${hint.direction.label} was enough to see them here.")
                }
                atMoment -> {
                    Text("Paused where $part hid $who.", fontSize = 20.sp)
                    if (hint != null) Text("Lean a little, forward or sideways, to look around it. You've moved $leanCm cm.")
                    else Text("A small lean from your seat wouldn't have shown them here.")
                }
                else -> Text("$part hid $who for a while.".replaceFirstChar { it.uppercase() })
            }
            VerdictKind.HIDDEN_BY_STREET ->
                if (atMoment) {
                    Text("Paused just before $who comes out from behind $thing.", fontSize = 20.sp)
                    Text("Leaning wouldn't help here: $thing hid them from you, and you from them.")
                } else Text("${thing.replaceFirstChar { it.uppercase() }} hid $who for a while.")
            VerdictKind.BEHIND_YOU ->
                if (atMoment) {
                    Text("Paused while $who is behind you, outside what you can see by turning your head.", fontSize = 20.sp)
                    Text("Look over your shoulder. A mirror or shoulder check might have shown them; this replay doesn't model mirrors.")
                } else Text("${who.replaceFirstChar { it.uppercase() }} was behind you for a while.")
            VerdictKind.IN_VIEW ->
                if (atMoment) {
                    Text("Paused %.1f s before you would have met. You can see $who here; they're highlighted.".format(toMeet ?: 0.0), fontSize = 20.sp)
                    Text("In this replay nothing hid them from you for longer than half a second.")
                } else Text("In this replay nothing blocked your view of $who.")
        }
        if (hasMoment && !atMoment) {
            Button(onClick = onMoment) {
                Text(
                    when (kind) {
                        VerdictKind.IN_VIEW -> "Go to just before you met"
                        VerdictKind.BEHIND_YOU -> "Go to when they were behind you"
                        else -> "Go to when they were hidden"
                    },
                )
            }
        }
    }
}

/** The headline: what the replay shows, worked out from the frames. Never who was at fault. */
@Composable
private fun VerdictBox(v: Verdict, sweep: com.heartlinmachado.sightline.core.Sweep?, ifStopped: Verdict?, who: String) {
    Column(
        modifier = Modifier.fillMaxWidth().background(LeanColor, RoundedCornerShape(18.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val lines = verdictLines(v, who)
        Text(lines.first(), fontSize = 18.sp)
        // A guessed stop that would change the answer goes right under the headline, just as big.
        if (ifStopped != null) Text(com.heartlinmachado.sightline.core.stopLine(ifStopped), fontSize = 18.sp)
        // If guessed speeds could change the answer, say so right under the headline, just as big.
        if (sweep != null) Text(sweepLine(v, sweep), fontSize = if (sweep.changes) 18.sp else 15.sp)
        for (line in lines.drop(1)) Text(line, fontSize = 15.sp)
    }
}

/** "The left windscreen pillar hid them in 4 of 9 likely speed combinations." */
fun sweepLine(v: Verdict, s: com.heartlinmachado.sightline.core.Sweep): String {
    val n = s.counts[v.kind] ?: 0
    val what = when (v.kind) {
        VerdictKind.HIDDEN_BY_CAR -> "${v.part?.label ?: "the car"} hid them"
        VerdictKind.HIDDEN_BY_STREET -> "${v.objectType?.label ?: "something on the street"} hid them"
        VerdictKind.BEHIND_YOU -> "they were behind you"
        VerdictKind.IN_VIEW -> "nothing blocked your view"
    }
    return if (!s.changes) "Speeds were guessed, but the result is the same in all ${s.total} likely speed combinations."
    else "Speeds were guessed, and they matter: $what in $n of ${s.total} likely speed combinations."
}

/** Plain-language lines for a verdict: the headline first. */
fun verdictLines(v: Verdict, who: String): List<String> {
    val Who = who.replaceFirstChar { it.uppercase() }
    val lines = mutableListOf<String>()
    when (v.kind) {
        VerdictKind.HIDDEN_BY_CAR -> lines += "${(v.part?.label ?: "the car").replaceFirstChar { it.uppercase() }} hid $who from you for %.1f s.".format(v.longestHidden)
        VerdictKind.HIDDEN_BY_STREET -> lines += "${(v.objectType?.label ?: "something on the street").replaceFirstChar { it.uppercase() }} hid $who from you for %.1f s, and hid you from them.".format(v.longestHidden)
        VerdictKind.BEHIND_YOU -> {
            lines += "$Who was behind you, outside what you can see by turning your head, for %.1f s.".format(v.longestHidden)
            lines += "A mirror or shoulder check might have shown them. The app doesn't model mirrors."
        }
        VerdictKind.IN_VIEW -> {
            lines += "In this replay, nothing blocked your view. $Who was in view for %.1f of the last %.1f seconds.".format(v.secondsInView, v.windowSeconds)
            lines += "The app can't know about glare, distraction or other traffic."
        }
    }
    val also = v.alsoHiddenBy.map(::causeLabel).distinct()
    if (also.isNotEmpty()) lines += "Also hidden briefly by " + also.joinToString(" and ") + "."
    return lines
}

fun causeLabel(c: HiddenBy): String = when (c) {
    HiddenBy.OutsideLookRange -> "being behind you"
    is HiddenBy.Part -> c.kind.label
    is HiddenBy.StreetObject -> c.type.label
}

/** What the other road user had a clear view of. "Clear view", because we don't know whether they looked. */
fun otherViewText(o: OtherView, who: String): String {
    val Who = who.replaceFirstChar { it.uppercase() }
    val time = if (o.secondsClear >= o.windowSeconds - 1e-6) "the whole time"
    else "for %.1f of the last %.1f seconds".format(o.secondsClear, o.windowSeconds)
    val facing = if (o.facingCar) "Your car was within a turn of their head." else "Your car was mostly behind them."
    val blocked = o.blockedBy?.let { " ${it.label.replaceFirstChar { c -> c.uppercase() }} hid it the rest of the time." } ?: ""
    return "$Who had a clear view of your car $time.$blocked $facing"
}

private val LeanColor = androidx.compose.ui.graphics.Color(0x33FFB020)

private fun inViewText(o: Outcome?, whenMet: String): String = when {
    o == null -> "the paths never cross."
    o.inViewFor == null -> "still hidden at the last moment."
    else -> "in view %.1f s before $whenMet.".format(o.inViewFor)
}

/** Replay the same story with one thing done differently, and compare. */
@Composable
private fun ChangeBox(
    who: String,
    change: Change,
    hint: LeanHint?,
    told: Outcome?,
    now: Outcome?,
    onChange: (Change) -> Unit,
) {
    val canLean = hint != null && hint.cm > 0
    Column(
        modifier = Modifier.fillMaxWidth().background(ChangeColor, RoundedCornerShape(18.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val options = listOfNotNull(
                Change.AS_TOLD to "As told",
                if (canLean) Change.LEAN to "Lean ${hint!!.cm} cm" else null,
                Change.WAIT to "Wait 1 s",
            )
            for ((c, label) in options) {
                Button(onClick = { onChange(c) }) { Text(if (c == change) "• $label" else label) }
            }
        }
        Text("Change one thing and replay the same moment. As told, ${who} came " + inViewText(told, "you met"), fontSize = 15.sp)
        when (change) {
            Change.AS_TOLD -> {}
            Change.LEAN -> Text(
                "Leaning ${hint?.cm} cm ${hint?.direction?.label} the whole way: " + inViewText(now, "you met"),
                fontSize = 16.sp,
            )
            Change.WAIT -> Text(
                "Setting off 1 s later: " + inViewText(now, "they reached your path") +
                    " You'd still be about %.0f m back.".format(now?.carShortByM ?: 0.0),
                fontSize = 16.sp,
            )
        }
    }
}

private val ChangeColor = androidx.compose.ui.graphics.Color(0x2233AAFF)

/** The scene the first bundled example builds, or null if the examples can't be read. */
private fun firstExampleScenario(ctx: android.content.Context): Scenario? =
    loadExamples(ctx).firstOrNull()?.let { e ->
        (com.heartlinmachado.sightline.core.StoryForm.fromMap(e.form).toResult() as? com.heartlinmachado.sightline.core.StoryResult.Ready)?.scenario
    }

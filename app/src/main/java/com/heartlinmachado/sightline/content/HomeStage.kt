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
import com.heartlinmachado.sightline.core.RoadUserKind
import com.heartlinmachado.sightline.core.Replay
import com.heartlinmachado.sightline.core.Scenario
import com.heartlinmachado.sightline.core.Vec3
import com.heartlinmachado.sightline.core.buildReplay
import com.heartlinmachado.sightline.core.driverSeesFrom
import com.heartlinmachado.sightline.core.LeanHint
import com.heartlinmachado.sightline.core.hiddenMomentIndex
import com.heartlinmachado.sightline.core.leanToSee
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

private const val SPATIAL_DATA = "com.picovr.permission.SPATIAL_DATA"
private val PANEL_AT_TABLE = Vector3(0.45f, 1.52f, -1.35f)
private val PANEL_IN_SEAT = Vector3(0.45f, 1.78f, -1.35f)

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
}


@Composable
fun HomeStage() {
    var scenario by remember { mutableStateOf(Scenario()) }
    var summary by remember { mutableStateOf<String?>(null) }
    var assumed by remember { mutableStateOf<Set<FormField>>(emptySet()) }
    var autoStory by remember { mutableStateOf<String?>(null) }
    var autoVoice by remember { mutableStateOf<String?>(null) }
    var fromStory by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var storyText by remember { mutableStateOf("") }
    // The story as told, and the same story with one thing changed.
    val told: Replay? = remember(scenario) { buildReplay(scenario) }
    val hint: LeanHint? = remember(told) {
        told?.let { r -> r.hiddenMomentIndex()?.let { leanToSee(r.scenario, r.frames[it]) } }
    }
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
    val refs = remember { SceneRefs() }
    var spot by remember { mutableStateOf(TableSpot.DEFAULT) }
    var searching by remember { mutableStateOf(false) }
    var searchTick by remember { mutableStateOf(0) }
    var sceneReady by remember { mutableStateOf(false) }
    // Seat switching fades to dark and back so the jump doesn't jolt.
    var fade by remember { mutableStateOf(0f) }
    var switching by remember { mutableStateOf(false) }
    // The moment the pillar hid them, and the smallest lean that would have shown them.
    val hiddenIdx = remember(replay) { replay?.hiddenMomentIndex() }
    var leanCm by remember { mutableStateOf(0) }
    var revealedCm by remember { mutableStateOf<Int?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val hmd = remember { HMDTrackingProvider() }
    DisposableEffect(hmd) {
        hmd.start()
        onDispose { hmd.stop() }
    }

    // Debug aid: the emulator can't lean, so debug builds can shift the head (metres, scene axes):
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
        val r = replay ?: return
        val i = hiddenIdx ?: return
        t = r.frames[i].t
        playing = false
        revealedCm = null
    }

    fun switchSeat(m: ViewMode) {
        mode = m
        revealedCm = null
        // In a seat the dashboard would hide the lower half of the panel, so lift it.
        refs.panel?.components?.get(TransformComponent::class.java)
            ?.setPosition(if (m == ViewMode.TABLE) PANEL_AT_TABLE else PANEL_IN_SEAT)
        if (m == ViewMode.TABLE) { seat = null; return }
        if (m == ViewMode.DRIVER) goToHiddenMoment()
        val (head, yaw) = headInAnchor() ?: (Vector3(0f, 1.6f, 0f) to 0.0)
        // The driver faces the road; the cyclist starts out looking at the car.
        val offset = replay?.let { r ->
            val f = frameAt(r, t)
            if (m == ViewMode.OTHER) -Math.toRadians(f.other.bearingLeftDeg(f.car.position)) else 0.0
        } ?: 0.0
        seat = SeatAnchor(head, yaw, offset)
    }

    /** Fade to dark, move, fade back. Debug builds can slow it: settings put global sightline_fade_ms 3000. */
    fun enter(m: ViewMode) {
        if (switching) return
        val total = android.provider.Settings.Global.getString(ctx.contentResolver, "sightline_fade_ms")
            ?.toLongOrNull()?.takeIf { com.heartlinmachado.sightline.BuildConfig.DEBUG } ?: 450L
        val outMs = total * 4 / 9
        val inMs = total - outMs
        switching = true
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
                autoStory = EXAMPLE_STORIES[(parts.getOrNull(1)?.toIntOrNull() ?: 0) % EXAMPLE_STORIES.size]
                return@LaunchedEffect
            }
            if (parts[0] == "VOICE") { autoVoice = parts.getOrNull(1) ?: "/data/local/tmp/story.pcm"; return@LaunchedEffect }
            parts.getOrNull(1)?.toDoubleOrNull()?.let { t = it; playing = false }
            ViewMode.values().firstOrNull { it.name == parts[0] }?.let { enter(it) }
        }
    }

    LaunchedEffect(scenario.other) { refs.scene?.kind = scenario.other }
    LaunchedEffect(scenario.carStop, refs.scene) {
        refs.scene?.driverStop = com.heartlinmachado.sightline.core.FourWayStop.driverHasStopLine(scenario.carStop)
    }

    // Per-frame: advance time, move the world, work out what the driver sees right now.
    LaunchedEffect(replay) {
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.0 else (now - last) / 1e9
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
                val before = liveSees
                liveSees = applyView(scene, r.scenario, f, mode, seat, spot) { headInAnchor() }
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
                    leanCm = (kotlin.math.sqrt(dx * dx + dy * dy + dz * dz) * 100).toInt()
                    // They came into view because the user leaned, not because time moved on.
                    if (!playing && revealedCm == null && leanCm >= 2 &&
                        before < Replay.HIDDEN_BELOW && liveSees >= Replay.HIDDEN_BELOW
                    ) revealedCm = leanCm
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
        },
        initial = { content, attachments ->
            val anchor = Entity()
            val scene = JunctionScene(scenario.cab, scenario.other)
            anchor.addChild(scene.root)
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
                    setPosition(Vector3(-0.62f, 1.62f, -1.35f))
                    setQuaternion(yawQuat(0.5))
                }
                anchor.addChild(this)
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
                        onEdit = { sc, f ->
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
                    kind = scenario.other,
                    summary = summary,
                    spotSource = spot.source,
                    searching = searching,
                    onFindTable = { searchTick++ },
                    onMode = { enter(it) },
                    onPlay = {
                        if (replay != null && t >= replay.frames.last().t) t = 0.0
                        playing = !playing
                        revealedCm = null
                    },
                    onRestart = { t = 0.0; playing = true; revealedCm = null },
                    onScrub = { t = it.toDouble(); playing = false; revealedCm = null },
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
                    onChange = { c -> if (c != change) { change = c; t = 0.0; playing = true; revealedCm = null } },
                )
            }
        },
    )
}

private fun frameAt(r: Replay, t: Double): Frame {
    val i = (t / r.dt).toInt().coerceIn(0, r.frames.lastIndex)
    return r.frames[i]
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
    head: () -> Pair<Vector3, Double>?,
): Double {
    when (mode) {
        ViewMode.TABLE -> {
            scene.root.components[TransformComponent::class.java]?.apply {
                setPosition(spot.position)
                setQuaternion(yawQuat(spot.yaw))
                setScaleVector(Vector3(spot.scale))
            }
            scene.show(f, f.driverEye, f.driverSees)
            return f.driverSees
        }
        ViewMode.DRIVER, ViewMode.OTHER -> {
            val s = seat ?: return f.driverSees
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
                return f.driverSees
            }
            // Where the user's eyes really are, in junction coordinates.
            val live = head()?.first ?: s.head
            val local = rotateY(Vector3(live.x - pos.x, live.y - pos.y, live.z - pos.z), -psi)
            val eye = local.toCore()
            val sees = driverSeesFrom(sc, f.car, f.other, eye)
            scene.show(f, eye, sees, inDriverSeat = true)
            return sees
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
    onChange: (Change) -> Unit,
) {
    Column(
        modifier = Modifier.width(520.dp).background(PanelColor, RoundedCornerShape(28.dp)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val placement = when {
            searching -> "Looking for a table in your room…"
            spotSource == TableSpot.Source.TABLE -> "On your table. Pinch and drag it to move it."
            spotSource == TableSpot.Source.SURFACE -> "On a flat surface in your room. Pinch and drag it to move it."
            spotSource == TableSpot.Source.MOVED -> "Moved. Pinch and drag it again any time."
            else -> "No table found, so it's floating in front of you. Pinch and drag it to move it."
        }
        val who = if (kind == RoadUserKind.PEDESTRIAN) "the person on foot" else "the cyclist"
        Text(summary ?: "Example: a cyclist from your left at a four-way stop", fontSize = 22.sp)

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
        if (mode == ViewMode.DRIVER) LeanBox(who, atHiddenMoment, hasHiddenMoment, leanCm, revealedCm, liveSees >= Replay.HIDDEN_BELOW, hint, onHiddenMoment)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPlay) { Text(if (playing) "Pause" else "Play") }
            Button(onClick = onRestart) { Text("Replay") }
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
        Text(
            if (liveSees < Replay.HIDDEN_BELOW) "You can see $pct% of $who: hidden by the pillar"
            else "You can see $pct% of $who",
            fontSize = 20.sp,
        )
        if (mode == ViewMode.OTHER) {
            Text("${who.replaceFirstChar { it.uppercase() }} could see your car the whole time.")
            Text(
                "Hidden for %.1f of the last %.1f seconds."
                    .format(replay.secondsHidden(), end),
            )
        }
        if (mode == ViewMode.TABLE) ChangeBox(who, change, hint, toldOutcome, outcome, onChange)
        if (mode == ViewMode.TABLE) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(placement, fontSize = 16.sp, modifier = Modifier.weight(1f))
            if (!searching && spotSource != TableSpot.Source.TABLE) Button(onClick = onFindTable) { Text("Find my table") }
        }
        Text("Estimated from your description. Not a record of what happened or of who was at fault.", fontSize = 14.sp)
    }
}


/** The driver's-seat moment: stop where the pillar hid them, then lean to look around it. */
@Composable
private fun LeanBox(
    who: String,
    atHiddenMoment: Boolean,
    hasHiddenMoment: Boolean,
    leanCm: Int,
    revealedCm: Int?,
    inViewNow: Boolean,
    hint: LeanHint?,
    onHiddenMoment: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().background(LeanColor, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when {
            !hasHiddenMoment -> Text("The pillar never hid $who in this replay.")
            revealedCm != null -> {
                Text(
                    if (inViewNow) "There they are. You leaned $revealedCm cm."
                    else "You saw them when you leaned $revealedCm cm. Lean again to look.",
                    fontSize = 22.sp,
                )
                if (hint != null && hint.cm > 0) {
                    Text("From the usual seat, about ${hint.cm} cm ${hint.direction.label} was enough to see them here.")
                }
            }
            atHiddenMoment -> {
                Text("Paused where the pillar hid $who.", fontSize = 20.sp)
                Text("Lean a little, forward or sideways, to look around it. You've moved $leanCm cm.")
            }
            else -> Text("Lean forward or sideways to look around the pillar.")
        }
        if (hasHiddenMoment && !atHiddenMoment) {
            Button(onClick = onHiddenMoment) { Text("Go to when they were hidden") }
        }
    }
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
        Text("As told, ${who} came " + inViewText(told, "you met"), fontSize = 16.sp)
        when (change) {
            Change.AS_TOLD -> Text("Change one thing and replay the same moment.", fontSize = 16.sp)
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

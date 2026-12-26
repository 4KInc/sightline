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
import androidx.compose.ui.input.pointer.pointerInput
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture

private const val SPATIAL_DATA = "com.picovr.permission.SPATIAL_DATA"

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
}


@Composable
fun HomeStage() {
    var scenario by remember { mutableStateOf(Scenario()) }
    var summary by remember { mutableStateOf<String?>(null) }
    var assumed by remember { mutableStateOf<Set<FormField>>(emptySet()) }
    var autoStory by remember { mutableStateOf<String?>(null) }
    var fromStory by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var storyText by remember { mutableStateOf("") }
    val replay: Replay? = remember(scenario) { buildReplay(scenario) }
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

    val hmd = remember { HMDTrackingProvider() }
    DisposableEffect(hmd) {
        hmd.start()
        onDispose { hmd.stop() }
    }

    fun headInAnchor(): Pair<Vector3, Double>? {
        val anchor = refs.anchor ?: return null
        val data = hmd.latestData as HMDTrackingData? ?: return null
        val pos = anchor.convertPositionFrom(data.hmdPose.position, null)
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

    fun enter(m: ViewMode) {
        mode = m
        if (m == ViewMode.TABLE) { seat = null; return }
        val (head, yaw) = headInAnchor() ?: (Vector3(0f, 1.6f, 0f) to 0.0)
        // The driver faces the road; the cyclist starts out looking at the car.
        val offset = replay?.let { r ->
            val f = frameAt(r, t)
            if (m == ViewMode.OTHER) -Math.toRadians(f.other.bearingLeftDeg(f.car.position)) else 0.0
        } ?: 0.0
        seat = SeatAnchor(head, yaw, offset)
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
            parts.getOrNull(1)?.toDoubleOrNull()?.let { t = it; playing = false }
            ViewMode.values().firstOrNull { it.name == parts[0] }?.let { enter(it) }
        }
    }

    LaunchedEffect(scenario.other) { refs.scene?.kind = scenario.other }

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
                liveSees = applyView(scene, r.scenario, f, mode, seat, spot) { headInAnchor() }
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
            refs.anchor = anchor
            refs.scene = scene
            refs.content = content
            sceneReady = true
            attachments.entity(id = "panel")?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0.45f, 1.52f, -1.35f))
                    setQuaternion(yawQuat(-0.5))
                }
                anchor.addChild(this)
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
                    },
                    onRestart = { t = 0.0; playing = true },
                    onScrub = { t = it.toDouble(); playing = false },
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPlay) { Text(if (playing) "Pause" else "Play") }
            Button(onClick = onRestart) { Text("Replay") }
        }
        Text("%.1f s before you would have met".format(end + 0.4 - t))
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
        Text("${who.replaceFirstChar { it.uppercase() }} could see your car the whole time.")
        Text(
            "Hidden for %.1f of the last %.1f seconds."
                .format(replay.secondsHidden(), end),
        )
        if (mode == ViewMode.DRIVER) Text("Lean forward or sideways to look around the pillar.")
        if (mode == ViewMode.TABLE) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(placement, fontSize = 16.sp, modifier = Modifier.weight(1f))
            if (!searching && spotSource != TableSpot.Source.TABLE) Button(onClick = onFindTable) { Text("Find my table") }
        }
        Text("Estimated from your description. Not a record of what happened or of who was at fault.", fontSize = 14.sp)
    }
}


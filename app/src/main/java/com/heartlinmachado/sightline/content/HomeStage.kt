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
}

private const val TABLE_SCALE = 0.015f
private val TABLE_POS = Vector3(-0.15f, 1.2f, -1.25f)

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
                liveSees = applyView(scene, r.scenario, f, mode, seat) { headInAnchor() }
            }
        }
    }

    SpatialView(
        initial = { content, attachments ->
            val anchor = Entity()
            val scene = JunctionScene(scenario.cab, scenario.other)
            anchor.addChild(scene.root)
            content.addEntity(anchor)
            refs.anchor = anchor
            refs.scene = scene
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
    head: () -> Pair<Vector3, Double>?,
): Double {
    when (mode) {
        ViewMode.TABLE -> {
            scene.root.components[TransformComponent::class.java]?.apply {
                setPosition(TABLE_POS)
                setQuaternion(yawQuat(0.0))
                setScaleVector(Vector3(TABLE_SCALE))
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
    onMode: (ViewMode) -> Unit,
    onPlay: () -> Unit,
    onRestart: () -> Unit,
    onScrub: (Float) -> Unit,
) {
    Column(
        modifier = Modifier.width(520.dp).background(PanelColor, RoundedCornerShape(28.dp)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
        Text("Estimated from your description. Not a record of what happened or of who was at fault.", fontSize = 14.sp)
    }
}


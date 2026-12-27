package com.heartlinmachado.sightline.content

import com.heartlinmachado.sightline.core.CabGeometry
import com.heartlinmachado.sightline.core.FourWayStop
import com.heartlinmachado.sightline.core.Frame
import com.heartlinmachado.sightline.core.Pose
import com.heartlinmachado.sightline.core.RoadUserKind
import com.heartlinmachado.sightline.core.Vec3
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.sqrt

private fun mat(r: Float, g: Float, b: Float, a: Float = 1f) =
    UnlitMaterial.create().apply { setBaseColor(Color4(r, g, b, a)) }

private fun Entity.place(pos: Vector3, rot: Quat = Quat.identity(), scale: Vector3 = Vector3(1f)) {
    components[TransformComponent::class.java]?.apply {
        setPosition(pos)
        setQuaternion(rot)
        setScaleVector(scale)
    }
}

private fun box(size: Vector3, color: UnlitMaterial) = ModelEntity(MeshResource.createBox(size = size), color)

/** A thin box from [a] to [b] (scene frame of the parent). */
private fun beam(a: Vector3, b: Vector3, thickness: Float, color: UnlitMaterial): Entity =
    box(Vector3(thickness, 1f, thickness), color).also { setBeam(it, a, b, thickness) }

private fun setBeam(e: Entity, a: Vector3, b: Vector3, thickness: Float) {
    val d = Vector3(b.x - a.x, b.y - a.y, b.z - a.z)
    val len = sqrt(d.x * d.x + d.y * d.y + d.z * d.z).coerceAtLeast(0.001f)
    e.place(
        pos = Vector3((a.x + b.x) / 2, (a.y + b.y) / 2, (a.z + b.z) / 2),
        rot = quatFromUp(d),
        scale = Vector3(1f, len, 1f),
    )
}

/**
 * The junction, the car and the other road user, built from simple shapes.
 * [root] is what gets moved and scaled for the table view and the seat views.
 */
class JunctionScene(private val cab: CabGeometry, initialKind: RoadUserKind) {
    val root = Entity()
    private val car = Entity()
    private val other = Entity()
    /** A red copy of the other road user drawn through everything, shown when they are hidden. */
    private val ghost = Entity()
    private val sightLine: Entity
    private val seen = mat(0.20f, 0.85f, 0.35f)
    private val hidden = mat(0.95f, 0.20f, 0.20f)
    private val hiddenLine: Entity
    private var sightIsRed = false
    private val otherForms = mutableMapOf<RoadUserKind, Entity>()
    private val ghostForms = mutableMapOf<RoadUserKind, Entity>()

    /** Invisible slab over the junction that hands and rays can grab to move the model. */
    val grabPad = Entity().apply {
        components.set(
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createBox(Vector3(34f, 3f, 34f))),
                physicsMaterial = PhysicsMaterialResource(),
            )
        )
        components.set(InteractableComponent())
        place(Vector3(0f, 1.5f, 0f))
    }

    private val stopMarks = Entity()

    /** Show the stop line and sign on the driver's approach. */
    var driverStop: Boolean = true
        set(v) { field = v; stopMarks.enabled = v }

    /** Which road user is shown; both figures are built once and swapped. */
    var kind: RoadUserKind = initialKind
        set(v) { field = v; applyKind() }

    init {
        buildRoad()
        buildCar()
        val jacket = mat(1.0f, 0.62f, 0.05f)
        val dark = mat(0.1f, 0.1f, 0.1f)
        val see = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1f, 0.15f, 0.15f, 1f))
            setOpacity(0.55f)
            setDepthTest(false)
            setDepthWrite(false)
        }
        for (k in RoadUserKind.entries) {
            otherForms[k] = Entity().also { buildOther(it, k, jacket, dark); other.addChild(it) }
            ghostForms[k] = Entity().also { buildOther(it, k, see, see); ghost.addChild(it) }
        }
        applyKind()
        ghost.enabled = false
        sightLine = beam(Vector3(0f), Vector3(0f, 1f, 0f), 0.04f, seen)
        hiddenLine = beam(Vector3(0f), Vector3(0f, 1f, 0f), 0.04f, hidden)
        hiddenLine.enabled = false
        root.addChild(car)
        root.addChild(other)
        root.addChild(ghost)
        root.addChild(sightLine)
        root.addChild(hiddenLine)
        root.addChild(grabPad)
    }

    private fun buildRoad() {
        val asphalt = mat(0.22f, 0.23f, 0.25f)
        val paint = mat(0.92f, 0.92f, 0.88f)
        val kerb = mat(0.55f, 0.55f, 0.52f)
        val arm = 40f
        val w = (FourWayStop.HALF_ROAD * 2).toFloat()
        // Two crossing roads, slightly above the floor of the scene.
        root.addChild(box(Vector3(w, 0.02f, arm * 2), asphalt).also { it.place(Vector3(0f, 0.01f, 0f)) })
        root.addChild(box(Vector3(arm * 2, 0.02f, w), asphalt).also { it.place(Vector3(0f, 0.011f, 0f)) })
        val h = FourWayStop.HALF_ROAD.toFloat()
        // Centre lines outside the junction box, and a stop line on each approach.
        for (sign in listOf(-1f, 1f)) {
            val mid = sign * (h + (arm - h) / 2)
            val len = arm - h
            root.addChild(box(Vector3(0.12f, 0.025f, len), paint).also { it.place(Vector3(0f, 0.012f, mid)) })
            root.addChild(box(Vector3(len, 0.025f, 0.12f), paint).also { it.place(Vector3(mid, 0.012f, 0f)) })
        }
        // A stop line and sign only on the driver's own approach, and only when the story had one.
        // (Core frame: the driver comes from the south, so scene z is positive.) No other
        // approach is drawn with a stop, because the story doesn't tell us about them.
        val lineZ = FourWayStop.STOP_LINE_CENTRE.toFloat()
        stopMarks.addChild(box(Vector3(h, 0.026f, FourWayStop.STOP_LINE_DEPTH.toFloat()), paint).also { it.place(Vector3(h / 2, 0.013f, lineZ)) })
        val signX = h + 0.5f
        val signZ = FourWayStop.STOP_LINE_BACK.toFloat() + 0.2f
        stopMarks.addChild(box(Vector3(0.06f, 2.1f, 0.06f), kerb).also { it.place(Vector3(signX, 0.15f + 1.05f, signZ)) })
        stopMarks.addChild(
            ModelEntity(MeshResource.createCylinder(radius = 0.3f, height = 0.03f), mat(0.80f, 0.08f, 0.08f)).also {
                // Face the sign towards the approaching driver (scene +z).
                it.place(Vector3(signX, 2.1f, signZ + 0.05f), Quat(0.7071068f, 0f, 0f, 0.7071068f))
            },
        )
        root.addChild(stopMarks)
        // Corner blocks so the junction reads as a street corner from above.
        for (sx in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
            val size = 6f
            root.addChild(
                box(Vector3(size, 0.15f, size), kerb).also {
                    it.place(Vector3(sx * (h + size / 2), 0.075f, sz * (h + size / 2)))
                },
            )
        }
    }

    private fun buildCar() {
        val body = mat(0.16f, 0.36f, 0.72f)
        val trim = mat(0.08f, 0.08f, 0.10f)
        val c = cab
        val hw = c.halfWidth.toFloat()
        val len = c.length.toFloat()
        val belt = c.beltline.toFloat()
        // Lower body: everything below the window line.
        car.addChild(
            box(Vector3(hw * 2, belt - 0.25f, len), body).also {
                it.place(Vector3(0f, 0.25f + (belt - 0.25f) / 2, 0f))
            },
        )
        // Pillars and roof, laid along the same lines the visibility maths uses.
        fun s(v: Vec3) = v.toScene()
        val lb = c.leftPillarBottom
        val lt = c.leftPillarTop
        val rb = Vec3(-lb.x, lb.y, lb.z)
        val rt = Vec3(-lt.x, lt.y, lt.z)
        val pw = c.pillarWidth.toFloat()
        car.addChild(beam(s(lb), s(lt), pw, trim))
        car.addChild(beam(s(rb), s(rt), pw, trim))
        val roofFront = lt.z
        val roofBack = c.rearOfCabin
        val roofLen = (roofFront - roofBack).toFloat()
        car.addChild(
            box(Vector3(hw * 2, 0.05f, roofLen), body).also {
                it.place(Vector3(0f, c.roofHeight.toFloat(), -((roofFront + roofBack) / 2).toFloat()))
            },
        )
        // Rear pillars so the cabin reads as a car from outside.
        for (x in listOf(-hw + 0.05f, hw - 0.05f)) {
            car.addChild(
                beam(Vector3(x, belt, -roofBack.toFloat()), Vector3(x, c.roofHeight.toFloat(), -roofBack.toFloat()), 0.14f, trim),
            )
        }
        // Wing mirror.
        car.addChild(box(Vector3(0.2f, 0.16f, 0.06f), trim).also { it.place(Vector3(-0.95f, 1.06f, -0.82f)) })
    }

    private fun applyKind() {
        for ((k, e) in otherForms) e.enabled = k == kind
        for ((k, e) in ghostForms) e.enabled = k == kind
    }

    private fun buildOther(other: Entity, otherKind: RoadUserKind, jacket: UnlitMaterial, dark: UnlitMaterial) {
        if (otherKind == RoadUserKind.CYCLIST) {
            for (z in listOf(-0.55f, 0.55f)) {
                other.addChild(
                    ModelEntity(MeshResource.createCylinder(radius = 0.34f, height = 0.05f), dark).also {
                        it.place(Vector3(0f, 0.34f, z), Quat(0f, 0f, 0.7071068f, 0.7071068f))
                    },
                )
            }
            other.addChild(beam(Vector3(0f, 0.34f, 0.55f), Vector3(0f, 0.95f, 0.1f), 0.05f, dark))
            other.addChild(beam(Vector3(0f, 0.34f, -0.55f), Vector3(0f, 0.95f, 0.1f), 0.05f, dark))
        }
        val hip = if (otherKind == RoadUserKind.CYCLIST) 1.0f else 0.9f
        other.addChild(
            ModelEntity(MeshResource.createCapsule(height = 0.75f, radius = 0.2f), jacket).also {
                it.place(Vector3(0f, hip + 0.3f, 0f))
            },
        )
        other.addChild(
            ModelEntity(MeshResource.createSphere(radius = 0.13f), jacket).also {
                it.place(Vector3(0f, otherKind.eyeHeight.toFloat() + 0.05f, 0f))
            },
        )
        if (otherKind == RoadUserKind.PEDESTRIAN) {
            other.addChild(beam(Vector3(-0.1f, 0f, 0f), Vector3(-0.1f, 0.9f, 0f), 0.12f, dark))
            other.addChild(beam(Vector3(0.1f, 0f, 0f), Vector3(0.1f, 0.9f, 0f), 0.12f, dark))
        }
    }

    private fun placePose(e: Entity, p: Pose) = e.place(p.position.toScene(), yawQuat(headingToYaw(p.yaw)))

    /**
     * Move everyone to [f] and draw the line of sight from the driver's eye.
     * In the driver's seat the line starts a little ahead of the eye so it doesn't fill the view,
     * and a red outline shows where a hidden road user really is.
     */
    fun show(f: Frame, eye: Vec3, driverSees: Double, inDriverSeat: Boolean = false, inOtherSeat: Boolean = false) {
        placePose(car, f.car)
        placePose(other, f.other)
        placePose(ghost, f.other)
        val targetCore = f.other.toWorld(Vec3(0.0, 1.1, 0.0))
        val target = if (inOtherSeat) {
            val d = eye - targetCore
            (targetCore + d * (1.2 / d.length)).toScene()
        } else targetCore.toScene()
        val start = if (inDriverSeat) {
            val d = targetCore - eye
            eye + d * (1.2 / d.length)
        } else eye
        val from = start.toScene()
        val red = driverSees < 0.25
        ghost.enabled = inDriverSeat && red
        val line = if (red) hiddenLine else sightLine
        (if (red) sightLine else hiddenLine).enabled = false
        line.enabled = true
        setBeam(line, from, target, if (inDriverSeat || inOtherSeat) 0.012f else 0.04f)
        sightIsRed = red
    }
}

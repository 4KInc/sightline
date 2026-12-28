package com.heartlinmachado.sightline.content

import com.heartlinmachado.sightline.core.CabGeometry
import com.heartlinmachado.sightline.core.FourWayStop
import com.heartlinmachado.sightline.core.Frame
import com.heartlinmachado.sightline.core.Pose
import com.heartlinmachado.sightline.core.Quad
import com.heartlinmachado.sightline.core.RoadUserKind
import com.heartlinmachado.sightline.core.StreetObject
import com.heartlinmachado.sightline.core.StreetObjectType
import com.heartlinmachado.sightline.core.Vec3
import com.heartlinmachado.sightline.core.lookBoxes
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
    /** The street beyond the table model: roads running on, buildings and trees. Seats only. */
    private val farRoot = Entity().apply { enabled = false }

    /** Show the far street (in the seats) or not (at the table, where it would spill off the table). */
    var showFar: Boolean = false
        set(v) { if (v != field) { field = v; farRoot.enabled = v } }
    private val streetRoot = Entity()
    private val streetMats = mapOf(
        StreetObjectType.PARKED_CAR to mat(0.55f, 0.58f, 0.62f),
        StreetObjectType.PARKED_VAN to mat(0.88f, 0.88f, 0.84f),
        StreetObjectType.HEDGE_OR_WALL to mat(0.22f, 0.45f, 0.20f),
    )
    private val streetShown = mutableListOf<Entity>()

    /** A soft yellow glow around the other road user, for the moment they first come into view. */
    private val halo = ModelEntity(
        MeshResource.createSphere(radius = 1.1f),
        UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1f, 0.85f, 0.2f, 1f))
            setOpacity(0.28f)
            setDepthWrite(false)
        },
    )

    /** Show the stop line and sign on the driver's approach. */
    var driverStop: Boolean = true
        set(v) { field = v; stopMarks.enabled = v }

    /** Which road user is shown; both figures are built once and swapped. */
    var kind: RoadUserKind = initialKind
        set(v) { field = v; applyKind() }

    init {
        buildRoad()
        buildCar()
        val figure = FigureMats(
            jacket = mat(1.0f, 0.62f, 0.05f),
            trousers = mat(0.16f, 0.18f, 0.24f),
            skin = mat(0.86f, 0.68f, 0.55f),
            helmet = mat(0.93f, 0.93f, 0.95f),
            frame = mat(0.80f, 0.12f, 0.16f),
            tyre = mat(0.07f, 0.07f, 0.08f),
        )
        val see = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1f, 0.15f, 0.15f, 1f))
            setOpacity(0.55f)
            setDepthTest(false)
            setDepthWrite(false)
        }
        for (k in RoadUserKind.entries) {
            otherForms[k] = Entity().also { buildOther(it, k, figure); other.addChild(it) }
            ghostForms[k] = Entity().also { buildOther(it, k, FigureMats(see, see, see, see, see, see)); ghost.addChild(it) }
        }
        applyKind()
        ghost.enabled = false
        sightLine = beam(Vector3(0f), Vector3(0f, 1f, 0f), 0.04f, seen)
        hiddenLine = beam(Vector3(0f), Vector3(0f, 1f, 0f), 0.04f, hidden)
        hiddenLine.enabled = false
        root.addChild(streetRoot)
        halo.enabled = false
        root.addChild(halo)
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
        // Lines, kerbs, pavements and grass, and in the seats the roads running on to buildings and
        // trees: laid out in core so nothing near is tall enough to block a sight line (StreetLookTest).
        val streetMats = mapOf(
            com.heartlinmachado.sightline.core.StreetPart.ROAD to asphalt,
            com.heartlinmachado.sightline.core.StreetPart.LINE to paint,
            com.heartlinmachado.sightline.core.StreetPart.KERB to mat(0.72f, 0.72f, 0.69f),
            com.heartlinmachado.sightline.core.StreetPart.PAVEMENT to mat(0.58f, 0.58f, 0.56f),
            com.heartlinmachado.sightline.core.StreetPart.GRASS to mat(0.33f, 0.50f, 0.27f),
            com.heartlinmachado.sightline.core.StreetPart.BUILDING to mat(0.80f, 0.76f, 0.70f),
            com.heartlinmachado.sightline.core.StreetPart.BUILDING_ALT to mat(0.66f, 0.60f, 0.56f),
            com.heartlinmachado.sightline.core.StreetPart.TRUNK to mat(0.36f, 0.26f, 0.18f),
            com.heartlinmachado.sightline.core.StreetPart.CANOPY to mat(0.20f, 0.40f, 0.20f),
            com.heartlinmachado.sightline.core.StreetPart.SKY to mat(0.70f, 0.82f, 0.93f),
        )
        for (b in com.heartlinmachado.sightline.core.streetLook() + com.heartlinmachado.sightline.core.skyLook()) {
            val e = box(
                Vector3((b.x1 - b.x0).toFloat(), (b.y1 - b.y0).toFloat(), (b.z1 - b.z0).toFloat()),
                streetMats.getValue(b.part),
            )
            e.place(Vec3((b.x0 + b.x1) / 2, (b.y0 + b.y1) / 2, (b.z0 + b.z1) / 2).toScene())
            (if (b.far) farRoot else root).addChild(e)
        }
        root.addChild(farRoot)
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
    }

    private fun buildCar() {
        val trim = mat(0.08f, 0.08f, 0.10f)
        val c = cab
        val mats = mapOf(
            com.heartlinmachado.sightline.core.LookPart.BODY to mat(0.16f, 0.36f, 0.72f),
            com.heartlinmachado.sightline.core.LookPart.INTERIOR to mat(0.17f, 0.17f, 0.19f),
            com.heartlinmachado.sightline.core.LookPart.DASHBOARD to mat(0.26f, 0.26f, 0.28f),
            com.heartlinmachado.sightline.core.LookPart.DOOR_TRIM to mat(0.42f, 0.42f, 0.44f),
            com.heartlinmachado.sightline.core.LookPart.WHEEL_RIM to mat(0.05f, 0.05f, 0.06f),
            com.heartlinmachado.sightline.core.LookPart.HEADLINER to mat(0.78f, 0.77f, 0.74f),
            com.heartlinmachado.sightline.core.LookPart.TYRE to mat(0.06f, 0.06f, 0.06f),
            com.heartlinmachado.sightline.core.LookPart.LIGHT to mat(0.95f, 0.93f, 0.80f),
        )
        // Body, cabin and bonnet: shaped in core so they hide nothing the maths doesn't (CarLookTest).
        for (b in c.lookBoxes()) car.addChild(lookBox(b, mats.getValue(b.part)))
        // Pillars: the exact flat strips the visibility maths uses, so what you see is what it counts.
        car.addChild(flatPanel(c.leftPillarQuad(), trim))
        car.addChild(flatPanel(c.rightPillarQuad(), trim))
        // Rear pillars so the cabin reads as a car from outside. They sit behind the driver,
        // further round than the answers look (the maths calls that "behind you").
        val hw = c.halfWidth.toFloat()
        val belt = c.beltline.toFloat()
        val roofBack = c.rearOfCabin
        for (x in listOf(-hw + 0.05f, hw - 0.05f)) {
            car.addChild(
                beam(Vector3(x, belt, -roofBack.toFloat()), Vector3(x, c.roofHeight.toFloat(), -roofBack.toFloat()), 0.14f, trim),
            )
        }
        // Wing mirrors, the same panels the maths uses.
        car.addChild(flatPanel(c.leftMirror, trim, thickness = 0.06f))
        car.addChild(flatPanel(c.rightMirror, trim, thickness = 0.06f))
    }

    /** A core [LookBox] (car frame) as a scene box. Flipping z flips handedness, so the third axis is rebuilt. */
    private fun lookBox(b: com.heartlinmachado.sightline.core.LookBox, m: UnlitMaterial): Entity {
        fun axis(v: Vec3) = Vector3(v.x.toFloat(), v.y.toFloat(), (-v.z).toFloat())
        val xa = axis(b.ax)
        val ya = axis(b.ay)
        val za = Vector3(xa.y * ya.z - xa.z * ya.y, xa.z * ya.x - xa.x * ya.z, xa.x * ya.y - xa.y * ya.x)
        val size = Vector3((b.half.x * 2).toFloat(), (b.half.y * 2).toFloat(), (b.half.z * 2).toFloat())
        return box(size, m).also { it.place(b.centre.toScene(), quatFromBasis(xa, ya, za)) }
    }

    /** A thin box covering the flat four-cornered panel [q] (car frame), [thickness] deep. */
    private fun flatPanel(q: Quad, m: UnlitMaterial, thickness: Float = 0.015f): Entity {
        val p0 = q.p0.toScene(); val p1 = q.p1.toScene(); val p3 = q.p3.toScene(); val p2 = q.p2.toScene()
        fun sub(a: Vector3, b: Vector3) = Vector3(a.x - b.x, a.y - b.y, a.z - b.z)
        fun len(v: Vector3) = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
        fun norm(v: Vector3) = len(v).let { Vector3(v.x / it, v.y / it, v.z / it) }
        fun cross(a: Vector3, b: Vector3) = Vector3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
        val width = sub(p1, p0); val up = sub(p3, p0)
        val xa = norm(width)
        val za = norm(cross(xa, up))
        val ya = cross(za, xa)
        val centre = Vector3((p0.x + p1.x + p2.x + p3.x) / 4, (p0.y + p1.y + p2.y + p3.y) / 4, (p0.z + p1.z + p2.z + p3.z) / 4)
        return box(Vector3(len(width), len(up), thickness), m).also { it.place(centre, quatFromBasis(xa, ya, za)) }
    }


    /** Draw the parked vehicles, hedges and walls that the maths uses to block both views. */
    fun setStreetObjects(objects: List<StreetObject>) {
        for (e in streetShown) streetRoot.removeChild(e)
        streetShown.clear()
        for (o in objects) {
            val m = streetMats[o.type] ?: continue
            val e = box(Vector3(o.sizeX.toFloat(), o.height.toFloat(), o.sizeZ.toFloat()), m).also {
                it.place(Vec3(o.centre.x, o.height / 2, o.centre.z).toScene())
            }
            streetRoot.addChild(e)
            streetShown += e
        }
    }

    private fun applyKind() {
        for ((k, e) in otherForms) e.enabled = k == kind
        for ((k, e) in ghostForms) e.enabled = k == kind
    }

    /** Colours for one road user figure; the red see-through copy passes the same material for all. */
    private class FigureMats(
        val jacket: UnlitMaterial,
        val trousers: UnlitMaterial,
        val skin: UnlitMaterial,
        val helmet: UnlitMaterial,
        val frame: UnlitMaterial,
        val tyre: UnlitMaterial,
    )

    /** A capsule from [a] to [b] (figure frame), [radius] thick. */
    private fun limb(a: Vector3, b: Vector3, radius: Float, m: UnlitMaterial): Entity {
        val d = Vector3(b.x - a.x, b.y - a.y, b.z - a.z)
        val len = sqrt(d.x * d.x + d.y * d.y + d.z * d.z)
        return ModelEntity(MeshResource.createCapsule(height = len + 2 * radius, radius = radius), m).also {
            it.place(Vector3((a.x + b.x) / 2, (a.y + b.y) / 2, (a.z + b.z) / 2), quatFromUp(d))
        }
    }

    private fun ball(at: Vector3, radius: Float, m: UnlitMaterial): Entity =
        ModelEntity(MeshResource.createSphere(radius = radius), m).also { it.place(at) }

    /**
     * The cyclist or walker, built from simple shapes inside the space the visibility maths samples
     * (0.35 m up to just above eye height, along the bike's length). Forward is -z here.
     */
    private fun buildOther(other: Entity, otherKind: RoadUserKind, m: FigureMats) {
        if (otherKind == RoadUserKind.CYCLIST) {
            val rear = Vector3(0f, 0.34f, 0.55f)
            val front = Vector3(0f, 0.34f, -0.55f)
            for (axle in listOf(rear, front)) {
                other.addChild(
                    ModelEntity(MeshResource.createCylinder(radius = 0.34f, height = 0.04f), m.tyre).also {
                        it.place(axle, Quat(0f, 0f, 0.7071068f, 0.7071068f))
                    },
                )
                other.addChild(
                    ModelEntity(MeshResource.createCylinder(radius = 0.27f, height = 0.05f), m.helmet).also {
                        it.place(axle, Quat(0f, 0f, 0.7071068f, 0.7071068f))
                    },
                )
            }
            val bb = Vector3(0f, 0.32f, 0.02f)
            val seat = Vector3(0f, 0.92f, 0.18f)
            val head = Vector3(0f, 0.86f, -0.40f)
            for ((a, b) in listOf(bb to seat, bb to head, seat to head, bb to rear, seat to rear, head to front)) {
                other.addChild(limb(a, b, 0.025f, m.frame))
            }
            val bar = Vector3(0f, 1.02f, -0.46f)
            other.addChild(limb(head, bar, 0.02f, m.frame))
            other.addChild(limb(Vector3(-0.22f, 1.02f, -0.46f), Vector3(0.22f, 1.02f, -0.46f), 0.018f, m.tyre))
            other.addChild(limb(Vector3(-0.05f, 0.95f, 0.26f), Vector3(0.05f, 0.95f, 0.10f), 0.04f, m.tyre)) // saddle
            // Rider, leaning forward to the bars.
            val hip = Vector3(0f, 1.00f, 0.16f)
            val shoulder = Vector3(0f, 1.42f, -0.16f)
            other.addChild(limb(hip, shoulder, 0.14f, m.jacket))
            for (side in listOf(-1f, 1f)) {
                other.addChild(limb(Vector3(side * 0.19f, 1.40f, -0.16f), Vector3(side * 0.21f, 1.03f, -0.44f), 0.045f, m.jacket))
                val knee = Vector3(side * 0.11f, 0.70f, if (side < 0) -0.16f else -0.02f)
                val foot = Vector3(side * 0.11f, if (side < 0) 0.42f else 0.24f, if (side < 0) -0.06f else 0.10f)
                other.addChild(limb(Vector3(side * 0.10f, 0.98f, 0.14f), knee, 0.065f, m.trousers))
                other.addChild(limb(knee, foot, 0.05f, m.trousers))
            }
            other.addChild(ball(Vector3(0f, 1.58f, -0.30f), 0.11f, m.skin))
            other.addChild(ball(Vector3(0f, 1.63f, -0.28f), 0.13f, m.helmet))
        } else {
            val hip = Vector3(0f, 0.92f, 0f)
            val shoulder = Vector3(0f, 1.40f, 0f)
            other.addChild(limb(hip, shoulder, 0.14f, m.jacket))
            for (side in listOf(-1f, 1f)) {
                // Mid-stride: one leg forward, the other back; arms swing the other way.
                val step = if (side < 0) -0.22f else 0.22f
                other.addChild(limb(Vector3(side * 0.10f, 0.92f, 0f), Vector3(side * 0.10f, 0.05f, step), 0.07f, m.trousers))
                other.addChild(limb(Vector3(side * 0.10f, 0.03f, step - 0.06f), Vector3(side * 0.10f, 0.03f, step + 0.08f), 0.04f, m.tyre))
                other.addChild(limb(Vector3(side * 0.21f, 1.38f, 0f), Vector3(side * 0.24f, 0.88f, -step * 0.7f), 0.045f, m.jacket))
            }
            other.addChild(ball(Vector3(0f, 1.60f, 0f), 0.11f, m.skin))
            other.addChild(ball(Vector3(0f, 1.66f, 0.02f), 0.09f, m.trousers)) // hair
        }
    }

    private fun placePose(e: Entity, p: Pose) = e.place(p.position.toScene(), yawQuat(headingToYaw(p.yaw)))

    /**
     * Move everyone to [f] and draw the line of sight from the driver's eye.
     * In the driver's seat no line is drawn: seen from that eye, any piece of the line points
     * straight at the other person, so it would cover them however short it was. A red outline
     * shows where a hidden road user really is instead.
     */
    fun show(f: Frame, eye: Vec3, driverSees: Double, inDriverSeat: Boolean = false, inOtherSeat: Boolean = false, highlight: Boolean = false) {
        placePose(car, f.car)
        placePose(other, f.other)
        halo.enabled = highlight
        if (highlight) halo.place(f.other.toWorld(Vec3(0.0, 1.0, 0.0)).toScene())
        placePose(ghost, f.other)
        val targetCore = f.other.toWorld(Vec3(0.0, 1.1, 0.0))
        val target = if (inOtherSeat) {
            val d = eye - targetCore
            (targetCore + d * (1.2 / d.length)).toScene()
        } else targetCore.toScene()
        val from = eye.toScene()
        val red = driverSees < 0.25
        ghost.enabled = inDriverSeat && red
        val line = if (red) hiddenLine else sightLine
        (if (red) sightLine else hiddenLine).enabled = false
        line.enabled = !inDriverSeat
        if (!inDriverSeat) setBeam(line, from, target, if (inOtherSeat) 0.012f else 0.04f)
        sightIsRed = red
    }
}

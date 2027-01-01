package com.heartlinmachado.sightline.content

import com.heartlinmachado.sightline.core.CabGeometry
import com.heartlinmachado.sightline.core.FigurePaint
import com.heartlinmachado.sightline.core.FigureShape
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
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.sqrt

/** Unlit: for the marks (sight line, outline, glow), the pillars and the lamps, which must not change with the light. */
private fun mat(r: Float, g: Float, b: Float, a: Float = 1f) =
    UnlitMaterial.create().apply { setBaseColor(Color4(r, g, b, a)) }

/** Lit by the sun and the sky. */
private fun pbr(r: Float, g: Float, b: Float, roughness: Float = 0.85f, metallic: Float = 0f) = Lighting.lit(r, g, b, roughness, metallic)

private fun Entity.place(pos: Vector3, rot: Quat = Quat.identity(), scale: Vector3 = Vector3(1f)) {
    components[TransformComponent::class.java]?.apply {
        setPosition(pos)
        setQuaternion(rot)
        setScaleVector(scale)
    }
}

private fun box(size: Vector3, color: Material) = ModelEntity(Meshes.box(size), color)

/** A thin box from [a] to [b] (scene frame of the parent). */
private fun beam(a: Vector3, b: Vector3, thickness: Float, color: Material): Entity =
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

    /** Lit models: they switch to the sky light once it has loaded. */
    private val litModels = mutableListOf<Entity>()
    private var skyLight: Entity? = null

    /** Give [this] its shadow setting; lit models also get the sky light. */
    private fun <E : Entity> E.shade(cast: Boolean, receive: Boolean = true, lit: Boolean = true): E {
        Lighting.shadow(this, cast, receive)
        if (lit) {
            litModels += this
            skyLight?.let { Lighting.useSkyLight(this, it) }
        }
        return this
    }

    /** Add the sky dome (seats only) and switch every lit model to the sky light. Called once both have loaded. */
    fun applySky(dome: Entity?, light: Entity?) {
        dome?.let { farRoot.addChild(it) }
        if (light != null) {
            root.addChild(light)
            skyLight = light
            for (e in litModels) Lighting.useSkyLight(e, light)
        }
    }

    /** The car, for sounds placed on it. */
    val carEntity: Entity get() = car

    /** The figure drawn for [kind] (only the current kind's is enabled), for sounds placed on it. */
    fun otherFigure(kind: RoadUserKind): Entity = otherForms.getValue(kind)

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
        StreetObjectType.PARKED_CAR to pbr(0.55f, 0.58f, 0.62f, 0.4f, 0.3f),
        StreetObjectType.PARKED_VAN to pbr(0.88f, 0.88f, 0.84f, 0.45f, 0.2f),
        StreetObjectType.HEDGE_OR_WALL to pbr(0.22f, 0.45f, 0.20f, 1f),
    )
    private val streetShown = mutableListOf<Entity>()
    /** Colours for the car's pieces, reused for the details on parked vehicles. */
    private lateinit var lookMats: Map<com.heartlinmachado.sightline.core.LookPart, Material>
    private val hedgeMat = pbr(0.22f, 0.45f, 0.20f, 1f)

    /** A soft yellow glow around the other road user, for the moment they first come into view. */
    private val halo = ModelEntity(
        Meshes.sphere(1.1f),
        UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1f, 0.85f, 0.2f, 1f))
            setOpacity(0.28f)
            setDepthWrite(false)
        },
    ).also { Lighting.shadow(it, cast = false, receive = false) }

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
            jacket = pbr(1.0f, 0.62f, 0.05f, 0.7f),
            trousers = pbr(0.16f, 0.18f, 0.24f, 0.9f),
            skin = pbr(0.86f, 0.68f, 0.55f, 0.6f),
            helmet = pbr(0.93f, 0.93f, 0.95f, 0.3f),
            frame = pbr(0.80f, 0.12f, 0.16f, 0.35f, 0.4f),
            tyre = pbr(0.07f, 0.07f, 0.08f, 0.95f),
            lit = true,
        )
        val see = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1f, 0.15f, 0.15f, 1f))
            setOpacity(0.55f)
            setDepthTest(false)
            setDepthWrite(false)
        }
        for (k in RoadUserKind.entries) {
            otherForms[k] = Entity().also { buildOther(it, k, figure); other.addChild(it) }
            ghostForms[k] = Entity().also { buildOther(it, k, FigureMats(see, see, see, see, see, see, lit = false)); ghost.addChild(it) }
        }
        applyKind()
        ghost.enabled = false
        sightLine = beam(Vector3(0f), Vector3(0f, 1f, 0f), 0.04f, seen).shade(cast = false, receive = false, lit = false)
        hiddenLine = beam(Vector3(0f), Vector3(0f, 1f, 0f), 0.04f, hidden).shade(cast = false, receive = false, lit = false)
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
        Lighting.addSun(root)
    }

    private fun buildRoad() {
        val asphalt = pbr(0.22f, 0.23f, 0.25f, 0.92f)
        val paint = pbr(0.92f, 0.92f, 0.88f, 0.7f)
        val kerb = pbr(0.55f, 0.55f, 0.52f, 0.85f)
        val arm = com.heartlinmachado.sightline.core.STREET_NEAR.toFloat()
        val w = (FourWayStop.HALF_ROAD * 2).toFloat()
        // Two crossing roads, slightly above the floor of the scene.
        val ASPHALT = GroundTextures.Surface.ASPHALT
        fun ground(size: Vector3, at: Vector3, m: com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial, surface: GroundTextures.Surface) =
            ModelEntity(GroundTextures.tiledBox(size, at, surface.tileM), m).shade(cast = false).also { it.place(at) }
        root.addChild(ground(Vector3(w, 0.02f, arm * 2), Vector3(0f, 0.01f, 0f), asphalt, ASPHALT))
        root.addChild(ground(Vector3(arm * 2, 0.02f, w), Vector3(0f, 0.011f, 0f), asphalt, ASPHALT))
        val h = FourWayStop.HALF_ROAD.toFloat()
        // Lines, kerbs, pavements and grass, and in the seats the roads running on to buildings and
        // trees: laid out in core so nothing near is tall enough to block a sight line (StreetLookTest).
        val kerbTop = pbr(0.72f, 0.72f, 0.69f, 0.85f)
        val pavement = pbr(0.58f, 0.58f, 0.56f, 0.9f)
        val grass = pbr(0.33f, 0.50f, 0.27f, 1f)
        // Ground pieces get real textures, repeating at their real size.
        val textured = mapOf(
            com.heartlinmachado.sightline.core.StreetPart.ROAD to ASPHALT,
            com.heartlinmachado.sightline.core.StreetPart.KERB to GroundTextures.Surface.PAVEMENT,
            com.heartlinmachado.sightline.core.StreetPart.PAVEMENT to GroundTextures.Surface.PAVEMENT,
            com.heartlinmachado.sightline.core.StreetPart.GRASS to GroundTextures.Surface.GRASS,
        )
        GroundTextures.load(
            mapOf(
                ASPHALT to listOf(asphalt),
                GroundTextures.Surface.PAVEMENT to listOf(kerbTop, pavement),
                GroundTextures.Surface.GRASS to listOf(grass),
                GroundTextures.Surface.HEDGE to listOf(hedgeMat),
            ),
        )
        val streetMats = mapOf(
            com.heartlinmachado.sightline.core.StreetPart.ROAD to asphalt,
            com.heartlinmachado.sightline.core.StreetPart.LINE to paint,
            com.heartlinmachado.sightline.core.StreetPart.KERB to kerbTop,
            com.heartlinmachado.sightline.core.StreetPart.PAVEMENT to pavement,
            com.heartlinmachado.sightline.core.StreetPart.GRASS to grass,
            com.heartlinmachado.sightline.core.StreetPart.BUILDING to pbr(0.80f, 0.76f, 0.70f, 0.85f),
            com.heartlinmachado.sightline.core.StreetPart.BUILDING_ALT to pbr(0.66f, 0.60f, 0.56f, 0.85f),
            // Window glass: dark and a little shiny, so it catches the sky.
            com.heartlinmachado.sightline.core.StreetPart.WINDOW to pbr(0.16f, 0.20f, 0.25f, 0.2f, 0.4f),
            com.heartlinmachado.sightline.core.StreetPart.DOOR to pbr(0.24f, 0.17f, 0.12f, 0.8f),
            com.heartlinmachado.sightline.core.StreetPart.ROOF to pbr(0.30f, 0.30f, 0.31f, 0.9f),
            com.heartlinmachado.sightline.core.StreetPart.TRUNK to pbr(0.36f, 0.26f, 0.18f, 0.95f),
            com.heartlinmachado.sightline.core.StreetPart.CANOPY to pbr(0.20f, 0.40f, 0.20f, 0.9f),
        )
        // Only what stands up near the junction casts a shadow; the ground receives them. The far
        // buildings and trees cast none, so the sun's shadow map only has to cover the junction and stays sharp.
        val standing = setOf(
            com.heartlinmachado.sightline.core.StreetPart.BUILDING, com.heartlinmachado.sightline.core.StreetPart.BUILDING_ALT,
            com.heartlinmachado.sightline.core.StreetPart.TRUNK, com.heartlinmachado.sightline.core.StreetPart.CANOPY,
        )
        // Far pieces with a plain colour (buildings, their windows, doors and roof edges, far road
        // lines) are merged into one mesh per material, so the hundreds of windows cost a few draws.
        val mergedGround = LinkedHashMap<Pair<com.heartlinmachado.sightline.core.StreetPart, Boolean>, MutableList<Pair<Vector3, Vector3>>>()
        val merged = LinkedHashMap<com.heartlinmachado.sightline.core.StreetPart, MutableList<Pair<Vector3, Vector3>>>()
        for (b in com.heartlinmachado.sightline.core.streetLook() + com.heartlinmachado.sightline.core.skyLook()) {
            val size = Vector3((b.x1 - b.x0).toFloat(), (b.y1 - b.y0).toFloat(), (b.z1 - b.z0).toFloat())
            val at = Vec3((b.x0 + b.x1) / 2, (b.y0 + b.y1) / 2, (b.z0 + b.z1) / 2).toScene()
            val m = streetMats.getValue(b.part)
            val surface = textured[b.part]
            // Tree crowns are drawn round, filling their box; trunks as round posts.
            val round = when (b.part) {
                com.heartlinmachado.sightline.core.StreetPart.CANOPY -> Meshes.sphere(0.5f)
                com.heartlinmachado.sightline.core.StreetPart.TRUNK -> Meshes.cylinder(0.5f, 1f)
                else -> null
            }
            if (surface != null) {
                // Textured ground: merged into one mesh per part and per near/far, like the far buildings.
                mergedGround.getOrPut(b.part to b.far) { mutableListOf() } += size to at
                continue
            }
            val e = when {
                round != null -> ModelEntity(round, m).shade(cast = b.part in standing && !b.far).also { it.place(at, scale = size) }
                b.far -> { merged.getOrPut(b.part) { mutableListOf() } += size to at; continue }
                else -> box(size, m).shade(cast = b.part in standing).also { it.place(at) }
            }
            (if (b.far) farRoot else root).addChild(e)
        }
        for ((key, boxes) in mergedGround) {
            val (part, far) = key
            val mesh = GroundTextures.mergedBoxes(boxes, textured.getValue(part).tileM)
            (if (far) farRoot else root).addChild(ModelEntity(mesh, streetMats.getValue(part)).shade(cast = false))
        }
        for ((part, boxes) in merged) {
            farRoot.addChild(ModelEntity(GroundTextures.mergedBoxes(boxes), streetMats.getValue(part)).shade(cast = false))
        }
        root.addChild(farRoot)
        // A stop line and sign only on the driver's own approach, and only when the story had one.
        // (Core frame: the driver comes from the south, so scene z is positive.) No other
        // approach is drawn with a stop, because the story doesn't tell us about them.
        val lineZ = FourWayStop.STOP_LINE_CENTRE.toFloat()
        stopMarks.addChild(box(Vector3(h, 0.026f, FourWayStop.STOP_LINE_DEPTH.toFloat()), paint).shade(cast = false).also { it.place(Vector3(h / 2, 0.013f, lineZ)) })
        val signX = h + 0.5f
        val signZ = FourWayStop.STOP_LINE_BACK.toFloat() + 0.2f
        stopMarks.addChild(box(Vector3(0.06f, 2.1f, 0.06f), kerb).shade(cast = true).also { it.place(Vector3(signX, 0.15f + 1.05f, signZ)) })
        stopMarks.addChild(
            ModelEntity(Meshes.cylinder(0.3f, 0.03f), pbr(0.80f, 0.08f, 0.08f, 0.5f)).shade(cast = true).also {
                // Face the sign towards the approaching driver (scene +z).
                it.place(Vector3(signX, 2.1f, signZ + 0.05f), Quat(0.7071068f, 0f, 0f, 0.7071068f))
            },
        )
        root.addChild(stopMarks)
    }

    private fun buildCar() {
        val trim = pbr(0.08f, 0.08f, 0.10f, 0.5f)
        // The front pillars stay unlit and dark: they are the strips the maths counts, and their edge
        // must stay sharp and dark whatever the sun does.
        val pillar = mat(0.08f, 0.08f, 0.10f)
        val c = cab
        val mats = mapOf(
            com.heartlinmachado.sightline.core.LookPart.BODY to pbr(0.16f, 0.36f, 0.72f, 0.7f, 0f),
            com.heartlinmachado.sightline.core.LookPart.INTERIOR to pbr(0.17f, 0.17f, 0.19f, 0.9f),
            com.heartlinmachado.sightline.core.LookPart.DASHBOARD to pbr(0.26f, 0.26f, 0.28f, 0.8f),
            com.heartlinmachado.sightline.core.LookPart.DOOR_TRIM to pbr(0.42f, 0.42f, 0.44f, 0.6f),
            com.heartlinmachado.sightline.core.LookPart.WHEEL_RIM to pbr(0.05f, 0.05f, 0.06f, 0.3f, 0.6f),
            com.heartlinmachado.sightline.core.LookPart.HEADLINER to pbr(0.78f, 0.77f, 0.74f, 0.9f),
            com.heartlinmachado.sightline.core.LookPart.TYRE to pbr(0.06f, 0.06f, 0.06f, 0.95f),
            com.heartlinmachado.sightline.core.LookPart.LIGHT to mat(0.95f, 0.93f, 0.80f),
            com.heartlinmachado.sightline.core.LookPart.FRAME to trim,
            // Shiny and pale: it reflects the sky light, as a mirror would. Nobody looks through it.
            com.heartlinmachado.sightline.core.LookPart.MIRROR_GLASS to pbr(0.72f, 0.80f, 0.86f, 0.1f, 0.8f),
            com.heartlinmachado.sightline.core.LookPart.SEAM to pbr(0.03f, 0.03f, 0.04f, 0.6f),
            com.heartlinmachado.sightline.core.LookPart.BUMPER to pbr(0.11f, 0.11f, 0.12f, 0.7f),
            com.heartlinmachado.sightline.core.LookPart.PLATE to pbr(0.90f, 0.90f, 0.86f, 0.5f),
            com.heartlinmachado.sightline.core.LookPart.TAIL_LIGHT to mat(0.72f, 0.05f, 0.06f),
            com.heartlinmachado.sightline.core.LookPart.GRILLE to pbr(0.04f, 0.04f, 0.05f, 0.45f, 0.4f),
            com.heartlinmachado.sightline.core.LookPart.SEAT to pbr(0.12f, 0.12f, 0.14f, 0.95f),
            com.heartlinmachado.sightline.core.LookPart.SCREEN to pbr(0.02f, 0.02f, 0.03f, 0.15f, 0.2f),
            com.heartlinmachado.sightline.core.LookPart.HUB to pbr(0.70f, 0.72f, 0.75f, 0.3f, 0.9f),
        )
        lookMats = mats
        // Body, cabin and bonnet: shaped in core so they hide nothing the maths doesn't (CarLookTest).
        for (b in c.lookBoxes()) {
            val m = mats.getValue(b.part)
            car.addChild(lookBox(b, m).shade(cast = true, lit = m is com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial))
        }
        // Pillars: the exact flat strips the visibility maths uses, so what you see is what it counts.
        car.addChild(flatPanel(c.leftPillarQuad(), pillar).shade(cast = true, receive = false, lit = false))
        car.addChild(flatPanel(c.rightPillarQuad(), pillar).shade(cast = true, receive = false, lit = false))
        // Rear pillars so the cabin reads as a car from outside. They sit behind the driver,
        // further round than the answers look (the maths calls that "behind you").
        val hw = c.halfWidth.toFloat()
        val belt = c.beltline.toFloat()
        val roofBack = c.rearOfCabin
        for (x in listOf(-hw + 0.05f, hw - 0.05f)) {
            car.addChild(
                beam(Vector3(x, belt, -roofBack.toFloat()), Vector3(x, c.roofHeight.toFloat(), -roofBack.toFloat()), 0.14f, trim).shade(cast = true),
            )
        }
        // Wing mirrors come from lookBoxes(): a glass face in a dark edge, inside the maths panel.
    }

    /** A core [LookBox] (car frame) as a scene box. Flipping z flips handedness, so the third axis is rebuilt. */
    private fun lookBox(b: com.heartlinmachado.sightline.core.LookBox, m: Material): Entity {
        fun axis(v: Vec3) = Vector3(v.x.toFloat(), v.y.toFloat(), (-v.z).toFloat())
        val xa = axis(b.ax)
        val ya = axis(b.ay)
        val za = Vector3(xa.y * ya.z - xa.z * ya.y, xa.z * ya.x - xa.x * ya.z, xa.x * ya.y - xa.y * ya.x)
        val size = Vector3((b.half.x * 2).toFloat(), (b.half.y * 2).toFloat(), (b.half.z * 2).toFloat())
        val basis = quatFromBasis(xa, ya, za)
        if (b.part == com.heartlinmachado.sightline.core.LookPart.TYRE || b.part == com.heartlinmachado.sightline.core.LookPart.HUB) {
            // A wheel inside its box, turning about the box's x axis (the car's width).
            val wheel = Meshes.cylinder(minOf(b.half.y, b.half.z).toFloat(), size.x)
            return ModelEntity(wheel, m).also { it.place(b.centre.toScene(), basis * Quat(0f, 0f, 0.7071068f, 0.7071068f)) }
        }
        // Rounded edges stay inside the box core checks, so they can only hide less.
        val mesh = Meshes.box(size, if (b.round > 0) b.round.toFloat() else 0f)
        return ModelEntity(mesh, m).also { it.place(b.centre.toScene(), basis) }
    }

    /** A thin box covering the flat four-cornered panel [q] (car frame), [thickness] deep. */
    private fun flatPanel(q: Quad, m: Material, thickness: Float = 0.015f): Entity {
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
        litModels.removeAll(streetShown)
        streetShown.clear()
        for (o in objects) {
            val bodyMat = streetMats[o.type] ?: continue
            // The maths box drawn solid, with thin details on its faces (StreetObjectLookTest checks
            // the drawing covers all the maths hides and next to nothing more).
            for (b in o.lookBoxes()) {
                val e = when (b.part) {
                    com.heartlinmachado.sightline.core.LookPart.HEDGE -> {
                        val at = b.centre.toScene()
                        val size = Vector3((b.half.x * 2).toFloat(), (b.half.y * 2).toFloat(), (b.half.z * 2).toFloat())
                        ModelEntity(GroundTextures.tiledBox(size, at, GroundTextures.Surface.HEDGE.tileM), hedgeMat).also { it.place(at) }
                    }
                    com.heartlinmachado.sightline.core.LookPart.BODY -> lookBox(b, bodyMat)
                    else -> lookBox(b, lookMats.getValue(b.part))
                }
                val lit = b.part != com.heartlinmachado.sightline.core.LookPart.LIGHT && b.part != com.heartlinmachado.sightline.core.LookPart.TAIL_LIGHT
                e.shade(cast = b.part == com.heartlinmachado.sightline.core.LookPart.BODY || b.part == com.heartlinmachado.sightline.core.LookPart.HEDGE, lit = lit)
                streetRoot.addChild(e)
                streetShown += e
            }
        }
    }

    private fun applyKind() {
        for ((k, e) in otherForms) e.enabled = k == kind
        for ((k, e) in ghostForms) e.enabled = k == kind
    }

    /** Colours for one road user figure; the red see-through copy passes the same material for all. */
    private class FigureMats(
        val jacket: Material,
        val trousers: Material,
        val skin: Material,
        val helmet: Material,
        val frame: Material,
        val tyre: Material,
        /** Lit (the person) or not (the red see-through copy). */
        val lit: Boolean,
    )

    /** A capsule from [a] to [b] (figure frame), [radius] thick. */
    private fun limb(a: Vector3, b: Vector3, radius: Float, m: Material): Entity {
        val d = Vector3(b.x - a.x, b.y - a.y, b.z - a.z)
        val len = sqrt(d.x * d.x + d.y * d.y + d.z * d.z)
        return ModelEntity(Meshes.capsule(len + 2 * radius, radius), m).also {
            it.place(Vector3((a.x + b.x) / 2, (a.y + b.y) / 2, (a.z + b.z) / 2), quatFromUp(d))
        }
    }

    private fun ball(at: Vector3, radius: Float, m: Material): Entity =
        ModelEntity(Meshes.sphere(radius), m).also { it.place(at) }

    /**
     * The cyclist or walker: exactly the pieces in core's [RoadUserKind.figure], which the
     * visibility maths also samples (FiguresTest checks every sample point sits on a piece).
     */
    private fun buildOther(other: Entity, otherKind: RoadUserKind, m: FigureMats) {
        val paint = mapOf(
            FigurePaint.JACKET to m.jacket, FigurePaint.TROUSERS to m.trousers, FigurePaint.SKIN to m.skin,
            FigurePaint.HELMET to m.helmet, FigurePaint.FRAME to m.frame, FigurePaint.TYRE to m.tyre,
            FigurePaint.RIM to m.helmet, FigurePaint.HAIR to m.trousers,
        )
        for (shape in otherKind.figure.shapes) {
            val mat = paint.getValue(shape.paint)
            other.addChild(
                // People never cast a shadow: a shadow showing round the pillar would give a hidden person away.
                when (shape) {
                    is FigureShape.Rod -> limb(shape.a.toScene(), shape.b.toScene(), shape.radius.toFloat(), mat)
                    is FigureShape.Ball -> ball(shape.centre.toScene(), shape.radius.toFloat(), mat)
                    is FigureShape.Wheel -> ModelEntity(
                        Meshes.cylinder(shape.radius.toFloat(), shape.thickness.toFloat()), mat,
                    ).also { it.place(shape.centre.toScene(), Quat(0f, 0f, 0.7071068f, 0.7071068f)) }
                }.shade(cast = false, receive = m.lit, lit = m.lit),
            )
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
        // In the cyclist's or walker's seat the camera is inside their head: their own body would
        // fill the view, so it isn't drawn there.
        // At the table only the middle 40 m is shown: anyone further out appears when they enter it.
        val atTable = !showFar
        fun onTable(p: Pose) = maxOf(kotlin.math.abs(p.position.x), kotlin.math.abs(p.position.z)) <= com.heartlinmachado.sightline.core.STREET_NEAR
        car.enabled = !atTable || onTable(f.car)
        other.enabled = !inOtherSeat && (!atTable || onTable(f.other))
        val bothShown = !atTable || (onTable(f.car) && onTable(f.other))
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
        line.enabled = !inDriverSeat && bothShown
        if (line.enabled) setBeam(line, from, target, if (inOtherSeat) 0.012f else 0.04f)
        sightIsRed = red
    }
}

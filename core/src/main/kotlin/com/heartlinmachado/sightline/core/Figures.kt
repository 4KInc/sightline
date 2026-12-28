package com.heartlinmachado.sightline.core

/** What colour a piece of a road user figure is drawn in. */
enum class FigurePaint { JACKET, TROUSERS, SKIN, HELMET, FRAME, TYRE, RIM, HAIR }

/** Which part of the body a sample point sits on. */
enum class BodyRegion(val upper: Boolean) {
    WHEEL(false), LEGS(false), HIPS(false), ARMS(false), HANDS(false),
    TORSO(true), SHOULDERS(true), HEAD(true),
}

/**
 * One drawn piece of a figure, in the figure's own frame (x right, y up, z forward, origin on
 * the ground under its middle). The app draws exactly these, and the sample points sit on them.
 */
sealed class FigureShape {
    abstract val paint: FigurePaint
    /** Is [p] inside this piece, allowing [slack] metres? */
    abstract fun contains(p: Vec3, slack: Double = 1e-6): Boolean

    /** A capsule from [a] to [b]. */
    data class Rod(val a: Vec3, val b: Vec3, val radius: Double, override val paint: FigurePaint) : FigureShape() {
        override fun contains(p: Vec3, slack: Double): Boolean {
            val d = b - a
            val t = (((p - a) dot d) / (d dot d)).coerceIn(0.0, 1.0)
            return (p - (a + d * t)).length <= radius + slack
        }
    }

    data class Ball(val centre: Vec3, val radius: Double, override val paint: FigurePaint) : FigureShape() {
        override fun contains(p: Vec3, slack: Double) = (p - centre).length <= radius + slack
    }

    /** A flat disc standing upright, its axle along x. */
    data class Wheel(val centre: Vec3, val radius: Double, val thickness: Double, override val paint: FigurePaint) : FigureShape() {
        override fun contains(p: Vec3, slack: Double): Boolean {
            val r = p - centre
            return kotlin.math.abs(r.x) <= thickness / 2 + slack &&
                kotlin.math.sqrt(r.y * r.y + r.z * r.z) <= radius + slack
        }
    }
}

/** A named point the visibility maths aims at, on the drawn figure. */
data class SamplePoint(val name: String, val at: Vec3, val region: BodyRegion)

/** A road user's drawn shape and the points the maths samples on it. */
class Figure(val shapes: List<FigureShape>, val points: List<SamplePoint>)

private fun lerp(a: Vec3, b: Vec3, t: Double) = a + (b - a) * t

/** A cyclist riding forward (+z), leaning to the bars. Dimensions in metres. */
val CYCLIST_FIGURE: Figure = run {
    val rear = Vec3(0.0, 0.34, -0.55)
    val front = Vec3(0.0, 0.34, 0.55)
    val bb = Vec3(0.0, 0.32, -0.02)
    val seat = Vec3(0.0, 0.92, -0.18)
    val head = Vec3(0.0, 0.86, 0.40)
    val bar = Vec3(0.0, 1.02, 0.46)
    val hip = Vec3(0.0, 1.00, -0.16)
    val shoulder = Vec3(0.0, 1.42, 0.16)
    fun armTop(s: Double) = Vec3(s * 0.19, 1.40, 0.16)
    fun hand(s: Double) = Vec3(s * 0.21, 1.03, 0.44)
    fun knee(s: Double) = Vec3(s * 0.11, 0.70, if (s < 0) 0.16 else 0.02)
    fun foot(s: Double) = Vec3(s * 0.11, if (s < 0) 0.42 else 0.24, if (s < 0) 0.06 else -0.10)
    val helmet = Vec3(0.0, 1.63, 0.28)
    val shapes = mutableListOf<FigureShape>()
    for (axle in listOf(rear, front)) {
        shapes += FigureShape.Wheel(axle, 0.34, 0.04, FigurePaint.TYRE)
        shapes += FigureShape.Wheel(axle, 0.27, 0.05, FigurePaint.RIM)
    }
    for ((a, b) in listOf(bb to seat, bb to head, seat to head, bb to rear, seat to rear, head to front)) {
        shapes += FigureShape.Rod(a, b, 0.025, FigurePaint.FRAME)
    }
    shapes += FigureShape.Rod(head, bar, 0.02, FigurePaint.FRAME)
    shapes += FigureShape.Rod(Vec3(-0.22, 1.02, 0.46), Vec3(0.22, 1.02, 0.46), 0.018, FigurePaint.TYRE)
    shapes += FigureShape.Rod(Vec3(-0.05, 0.95, -0.26), Vec3(0.05, 0.95, -0.10), 0.04, FigurePaint.TYRE) // saddle
    shapes += FigureShape.Rod(hip, shoulder, 0.14, FigurePaint.JACKET)
    for (s in listOf(-1.0, 1.0)) {
        shapes += FigureShape.Rod(armTop(s), hand(s), 0.045, FigurePaint.JACKET)
        shapes += FigureShape.Rod(Vec3(s * 0.10, 0.98, -0.14), knee(s), 0.065, FigurePaint.TROUSERS)
        shapes += FigureShape.Rod(knee(s), foot(s), 0.05, FigurePaint.TROUSERS)
    }
    shapes += FigureShape.Ball(Vec3(0.0, 1.58, 0.30), 0.11, FigurePaint.SKIN)
    shapes += FigureShape.Ball(helmet, 0.13, FigurePaint.HELMET)
    // Twelve points: two on the wheels, the rest on the rider.
    val points = listOf(
        SamplePoint("front wheel", front, BodyRegion.WHEEL),
        SamplePoint("rear wheel", rear, BodyRegion.WHEEL),
        SamplePoint("knee", knee(-1.0), BodyRegion.LEGS),
        SamplePoint("pedal foot", foot(1.0), BodyRegion.LEGS),
        SamplePoint("hips", hip, BodyRegion.HIPS),
        SamplePoint("mid-torso", lerp(hip, shoulder, 0.5), BodyRegion.TORSO),
        SamplePoint("shoulders", shoulder, BodyRegion.SHOULDERS),
        SamplePoint("left hand", hand(-1.0), BodyRegion.HANDS),
        SamplePoint("right hand", hand(1.0), BodyRegion.HANDS),
        SamplePoint("left forearm", lerp(armTop(-1.0), hand(-1.0), 0.6), BodyRegion.ARMS),
        SamplePoint("right forearm", lerp(armTop(1.0), hand(1.0), 0.6), BodyRegion.ARMS),
        SamplePoint("helmet", helmet + Vec3(0.0, 0.05, 0.0), BodyRegion.HEAD),
    )
    Figure(shapes, points)
}

/** A person walking forward (+z), mid-stride. Dimensions in metres. */
val WALKER_FIGURE: Figure = run {
    val hip = Vec3(0.0, 0.92, 0.0)
    val shoulder = Vec3(0.0, 1.40, 0.0)
    // The left leg is forward, the right back; arms swing the other way.
    fun step(s: Double) = if (s < 0) 0.22 else -0.22
    fun legTop(s: Double) = Vec3(s * 0.10, 0.92, 0.0)
    fun ankle(s: Double) = Vec3(s * 0.10, 0.05, step(s))
    fun hand(s: Double) = Vec3(s * 0.24, 0.88, -step(s) * 0.7)
    val shapes = mutableListOf<FigureShape>()
    shapes += FigureShape.Rod(hip, shoulder, 0.14, FigurePaint.JACKET)
    for (s in listOf(-1.0, 1.0)) {
        shapes += FigureShape.Rod(legTop(s), ankle(s), 0.07, FigurePaint.TROUSERS)
        shapes += FigureShape.Rod(Vec3(s * 0.10, 0.03, step(s) + 0.06), Vec3(s * 0.10, 0.03, step(s) - 0.08), 0.04, FigurePaint.TYRE)
        shapes += FigureShape.Rod(Vec3(s * 0.21, 1.38, 0.0), hand(s), 0.045, FigurePaint.JACKET)
    }
    shapes += FigureShape.Ball(Vec3(0.0, 1.60, 0.0), 0.11, FigurePaint.SKIN)
    shapes += FigureShape.Ball(Vec3(0.0, 1.66, -0.02), 0.09, FigurePaint.HAIR)
    val shin = (0.92 - 0.35) / 0.87
    val points = listOf(
        SamplePoint("front shin", lerp(legTop(-1.0), ankle(-1.0), shin), BodyRegion.LEGS),
        SamplePoint("back shin", lerp(legTop(1.0), ankle(1.0), shin), BodyRegion.LEGS),
        SamplePoint("hips", hip, BodyRegion.HIPS),
        SamplePoint("mid-torso", lerp(hip, shoulder, 0.5), BodyRegion.TORSO),
        SamplePoint("shoulders", shoulder, BodyRegion.SHOULDERS),
        SamplePoint("left hand", hand(-1.0), BodyRegion.HANDS),
        SamplePoint("right hand", hand(1.0), BodyRegion.HANDS),
        SamplePoint("head", Vec3(0.0, 1.62, 0.0), BodyRegion.HEAD),
    )
    Figure(shapes, points)
}

package com.heartlinmachado.sightline.core

/** Who is telling the story. */
enum class Teller { DRIVER, CYCLIST, PEDESTRIAN }

enum class FormMovement { STRAIGHT, LEFT, RIGHT, UNKNOWN }
enum class FormKind { CYCLIST, PEDESTRIAN, UNKNOWN }

/** Where the *other* party came from, as the teller saw it while approaching the junction. */
enum class FormDirection { FROM_LEFT, FROM_RIGHT, ONCOMING, SAME_DIRECTION, UNKNOWN }

/** Whether the car stopped first. UNKNOWN keeps the car moving and marks that as a guess. */
enum class FormStop { STOPPED, ROLLED, NO_STOP, UNKNOWN }

/** The parts of the scene the app shows as editable chips. */
enum class FormField { CAR_MOVEMENT, ROAD_USER, CAME_FROM, CAR_SPEED, OTHER_SPEED, CAR_STOP, STREET_OBJECT }

/** Something on the street the story says got in the way. */
enum class FormObject { NONE, PARKED_CAR, PARKED_VAN, HEDGE_OR_WALL }
enum class FormSide { LEFT, RIGHT, UNKNOWN }

/**
 * The fixed form the AI fills in from a near-miss story. The AI only reads the story;
 * turning the form into a scene (perspective, paths, speeds, defaults) is done here in code.
 */
data class StoryForm(
    val usable: Boolean,
    val notSupported: String?,
    val teller: Teller,
    val carMovement: FormMovement,
    val roadUser: FormKind,
    val cameFrom: FormDirection,
    val carSpeedKmh: Double?,
    val otherSpeedKmh: Double?,
    val carStop: FormStop = FormStop.UNKNOWN,
    val streetObject: FormObject = FormObject.NONE,
    val streetObjectSide: FormSide = FormSide.UNKNOWN,
    val stated: Set<FormField>,
    val question: String?,
    val summary: String,
) {
    companion object {
        /** JSON Schema for structured output. Every field is required; unknowns use UNKNOWN or null. */
        val SCHEMA_JSON: String = """
{
  "type": "object",
  "additionalProperties": false,
  "required": ["usable", "not_supported", "teller", "car_movement", "road_user", "came_from",
               "car_stop", "street_object", "street_object_side", "car_speed_kmh", "other_speed_kmh", "stated", "question", "summary"],
  "properties": {
    "usable": {"type": "boolean", "description": "True if the story is one car and one cyclist or pedestrian meeting (or nearly meeting) at an ordinary crossroads or T-junction."},
    "not_supported": {"type": ["string", "null"], "description": "If usable is false: a short plain reason, e.g. 'It happened at a roundabout.' Otherwise null."},
    "teller": {"type": "string", "enum": ["DRIVER", "CYCLIST", "PEDESTRIAN"], "description": "Who is telling the story."},
    "car_movement": {"type": "string", "enum": ["STRAIGHT", "LEFT", "RIGHT", "UNKNOWN"], "description": "What the car did at the junction, from the car's own point of view."},
    "road_user": {"type": "string", "enum": ["CYCLIST", "PEDESTRIAN", "UNKNOWN"], "description": "The person who was not in the car."},
    "came_from": {"type": "string", "enum": ["FROM_LEFT", "FROM_RIGHT", "ONCOMING", "SAME_DIRECTION", "UNKNOWN"], "description": "Where the OTHER party came from, as seen by the TELLER while approaching the junction. If the teller is the driver this is where the cyclist or pedestrian came from; if the teller is the cyclist or pedestrian this is where the car came from."},
    "car_stop": {"type": "string", "enum": ["STOPPED", "ROLLED", "NO_STOP", "UNKNOWN"], "description": "STOPPED: the story says or clearly implies the car stopped and then set off (e.g. 'pulling out from the stop sign'). ROLLED: the driver went through a stop without fully stopping. NO_STOP: the car had no stop, or the story says it didn't stop. UNKNOWN: the story doesn't say."},
    "street_object": {"type": "string", "enum": ["NONE", "PARKED_CAR", "PARKED_VAN", "HEDGE_OR_WALL"], "description": "Something on the street the story says was in the way or that they came out from behind. NONE if the story doesn't mention one."},
    "street_object_side": {"type": "string", "enum": ["LEFT", "RIGHT", "UNKNOWN"], "description": "Which side of the CAR the street object was on, as the driver approached. UNKNOWN if not clear."},
    "car_speed_kmh": {"type": ["number", "null"], "description": "The car's speed in km/h if the story gives one (convert mph), else null."},
    "other_speed_kmh": {"type": ["number", "null"], "description": "The cyclist's or pedestrian's speed in km/h if the story gives one, else null."},
    "stated": {"type": "array", "items": {"type": "string", "enum": ["CAR_MOVEMENT", "ROAD_USER", "CAME_FROM", "CAR_SPEED", "OTHER_SPEED", "CAR_STOP"]}, "description": "Which fields the story actually says, as opposed to ones you had to guess."},
    "question": {"type": ["string", "null"], "description": "One short question to ask the teller when came_from is UNKNOWN or the story contradicts itself. Null when nothing essential is missing."},
    "summary": {"type": "string", "description": "One plain sentence restating what happened, from the teller's point of view."}
  }
}
""".trim()

        fun fromJson(text: String): StoryForm = fromMap(MiniJson.parse(text) as Map<*, *>)

        fun fromMap(m: Map<*, *>): StoryForm {
            fun str(k: String) = m[k] as? String
            fun num(k: String) = (m[k] as? Number)?.toDouble()
            return StoryForm(
                usable = m["usable"] as? Boolean ?: false,
                notSupported = str("not_supported")?.takeIf { it.isNotBlank() },
                teller = enumOr(str("teller"), Teller.DRIVER),
                carMovement = enumOr(str("car_movement"), FormMovement.UNKNOWN),
                roadUser = enumOr(str("road_user"), FormKind.UNKNOWN),
                cameFrom = enumOr(str("came_from"), FormDirection.UNKNOWN),
                carSpeedKmh = num("car_speed_kmh"),
                otherSpeedKmh = num("other_speed_kmh"),
                carStop = enumOr(str("car_stop"), FormStop.UNKNOWN),
                streetObject = enumOr(str("street_object"), FormObject.NONE),
                streetObjectSide = enumOr(str("street_object_side"), FormSide.UNKNOWN),
                stated = (m["stated"] as? List<*>).orEmpty()
                    .mapNotNull { s -> FormField.entries.firstOrNull { it.name == s } }.toSet(),
                question = str("question")?.takeIf { it.isNotBlank() },
                summary = str("summary").orEmpty(),
            )
        }

        private inline fun <reified E : Enum<E>> enumOr(s: String?, d: E): E =
            enumValues<E>().firstOrNull { it.name == s } ?: d
    }
}

sealed interface StoryResult {
    /** A scene to replay, plus which parts were guessed (shown as "estimated" chips). */
    data class Ready(val scenario: Scenario, val assumed: Set<FormField>, val summary: String) : StoryResult
    /** Something essential is missing; ask the teller this one question. */
    data class Ask(val question: String) : StoryResult
    /** The story is outside what the replay can show. */
    data class NotSupported(val reason: String) : StoryResult
}

const val DEFAULT_CAR_STRAIGHT_KMH = 36.0
const val DEFAULT_CAR_TURNING_KMH = 20.0
const val DEFAULT_CYCLIST_KMH = 15.0
const val DEFAULT_PEDESTRIAN_KMH = 5.0
/**
 * Speed of a car rolling through a stop without stopping, km/h: 1.38 m/s, the median speed at the
 * stop sign of the "rolling stop" group (957 of 2,909 vehicles) in Wen, Fu, Fu, Keung and Zhong,
 * "Driver Behavior Classification at Stop-Controlled Intersections Using Video-Based Trajectory
 * Data", Sustainability 13(3), 1404 (2021), Table 4. doi:10.3390/su13031404
 */
const val DEFAULT_CAR_ROLLING_KMH = 1.38 * 3.6

/**
 * Where the cyclist or pedestrian came from relative to the car, given where the teller
 * says the other party came from. Only differs when the teller is not the driver.
 */
fun toCarFrame(teller: Teller, cameFrom: FormDirection): OtherApproach? {
    val a = when (cameFrom) {
        FormDirection.FROM_LEFT -> OtherApproach.FROM_LEFT
        FormDirection.FROM_RIGHT -> OtherApproach.FROM_RIGHT
        FormDirection.ONCOMING -> OtherApproach.ONCOMING
        FormDirection.SAME_DIRECTION -> OtherApproach.SAME_DIRECTION
        FormDirection.UNKNOWN -> return null
    }
    if (teller == Teller.DRIVER) return a
    // The car came from the teller's left, so the teller came from the car's right, and so on.
    return when (a) {
        OtherApproach.FROM_LEFT -> OtherApproach.FROM_RIGHT
        OtherApproach.FROM_RIGHT -> OtherApproach.FROM_LEFT
        else -> a
    }
}

fun StoryForm.toResult(): StoryResult {
    if (!usable || notSupported != null) {
        return StoryResult.NotSupported(
            notSupported ?: "Sightline replays one car and one cyclist or pedestrian at a crossroads."
        )
    }
    val approach = toCarFrame(teller, cameFrom)
        ?: return StoryResult.Ask(question ?: defaultQuestion())

    val assumed = mutableSetOf<FormField>()
    val kind = when (teller) {
        Teller.CYCLIST -> RoadUserKind.CYCLIST
        Teller.PEDESTRIAN -> RoadUserKind.PEDESTRIAN
        Teller.DRIVER -> when (roadUser) {
            FormKind.PEDESTRIAN -> RoadUserKind.PEDESTRIAN
            FormKind.CYCLIST -> RoadUserKind.CYCLIST
            FormKind.UNKNOWN -> RoadUserKind.CYCLIST.also { assumed += FormField.ROAD_USER }
        }
    }
    val movement = when (carMovement) {
        FormMovement.STRAIGHT -> Movement.STRAIGHT
        FormMovement.LEFT -> Movement.LEFT
        FormMovement.RIGHT -> Movement.RIGHT
        FormMovement.UNKNOWN -> Movement.STRAIGHT.also { assumed += FormField.CAR_MOVEMENT }
    }
    if (findConflict(FourWayStop.carPath(movement), FourWayStop.otherPath(approach)) == null) {
        return StoryResult.Ask(crossingQuestion(movement, approach, kind))
    }

    val stop = when (carStop) {
        FormStop.STOPPED -> CarStop.STOPPED
        FormStop.ROLLED -> CarStop.ROLLED
        FormStop.NO_STOP -> CarStop.NO_STOP
        FormStop.UNKNOWN -> CarStop.NO_STOP.also { assumed += FormField.CAR_STOP }
    }
    val carDefault = when {
        stop == CarStop.ROLLED -> DEFAULT_CAR_ROLLING_KMH
        movement == Movement.STRAIGHT -> DEFAULT_CAR_STRAIGHT_KMH
        else -> DEFAULT_CAR_TURNING_KMH
    }
    val otherDefault = if (kind == RoadUserKind.PEDESTRIAN) DEFAULT_PEDESTRIAN_KMH else DEFAULT_CYCLIST_KMH
    val otherMax = if (kind == RoadUserKind.PEDESTRIAN) 15.0 else 45.0
    val carSpeed = carSpeedKmh?.coerceIn(5.0, 90.0) ?: carDefault
    val otherSpeed = otherSpeedKmh?.coerceIn(2.0, otherMax) ?: otherDefault

    for (f in FormField.entries - FormField.STREET_OBJECT) {
        if (f !in stated) assumed += f
    }
    if (teller != Teller.DRIVER) assumed -= FormField.ROAD_USER // the teller is the road user

    var scenario = Scenario(
        yourMovement = movement,
        yourSpeedKmh = carSpeed,
        other = kind,
        otherApproach = approach,
        otherSpeedKmh = otherSpeed,
        carStop = stop,
    )
    val objType = when (streetObject) {
        FormObject.NONE -> StreetObjectType.NONE
        FormObject.PARKED_CAR -> StreetObjectType.PARKED_CAR
        FormObject.PARKED_VAN -> StreetObjectType.PARKED_VAN
        FormObject.HEDGE_OR_WALL -> StreetObjectType.HEDGE_OR_WALL
    }
    if (objType != StreetObjectType.NONE) {
        val side = when (streetObjectSide) {
            FormSide.LEFT -> Side.LEFT
            FormSide.RIGHT -> Side.RIGHT
            FormSide.UNKNOWN -> sideTowards(approach)
        }
        scenario = scenario.withStreetObject(objType, side)
        // The story names the object, but where exactly it stood and how big it was are estimates.
        assumed += FormField.STREET_OBJECT
    }
    return StoryResult.Ready(scenario, assumed, summary)
}

/** With no side given, the object goes on the side they came from (a guess). */
fun sideTowards(a: OtherApproach): Side = when (a) {
    OtherApproach.FROM_RIGHT, OtherApproach.SAME_DIRECTION -> Side.RIGHT
    OtherApproach.FROM_LEFT, OtherApproach.ONCOMING -> Side.LEFT
}

private fun StoryForm.defaultQuestion(): String = when (teller) {
    Teller.DRIVER -> "Where did they come from: your left, your right, towards you, or alongside you going your way?"
    else -> "Where did the car come from: your left, your right, towards you, or from behind you?"
}

private fun crossingQuestion(m: Movement, a: OtherApproach, kind: RoadUserKind): String {
    val car = when (m) {
        Movement.STRAIGHT -> "the car going straight on"
        Movement.LEFT -> "the car turning left"
        Movement.RIGHT -> "the car turning right"
    }
    val who = if (kind == RoadUserKind.PEDESTRIAN) "the person on foot" else "the cyclist"
    val from = when (a) {
        OtherApproach.FROM_LEFT -> "coming from the car's left"
        OtherApproach.FROM_RIGHT -> "coming from the car's right"
        OtherApproach.ONCOMING -> "coming towards the car"
        OtherApproach.SAME_DIRECTION -> "going the same way as the car"
    }
    return "With $car and $who $from, their paths wouldn't cross. Which part is different?"
}

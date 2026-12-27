package com.heartlinmachado.sightline.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heartlinmachado.sightline.core.CarStop
import com.heartlinmachado.sightline.core.DEFAULT_CAR_ROLLING_KMH
import com.heartlinmachado.sightline.core.DEFAULT_CYCLIST_KMH
import com.heartlinmachado.sightline.core.DEFAULT_PEDESTRIAN_KMH
import com.heartlinmachado.sightline.core.FormField
import com.heartlinmachado.sightline.core.Movement
import com.heartlinmachado.sightline.core.OtherApproach
import com.heartlinmachado.sightline.core.RoadUserKind
import com.heartlinmachado.sightline.core.Scenario
import com.heartlinmachado.sightline.core.Side
import com.heartlinmachado.sightline.core.StreetObjectType
import com.heartlinmachado.sightline.core.withStreetObject
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Text

private val GuessTint = Color(0xFFFFF1D6)

/**
 * What Sightline understood from the story, one row per detail. Details the story didn't
 * give are marked "guess" until the user changes or confirms them. Tapping a value cycles it.
 */
@Composable
fun SceneEditor(
    fromStory: Boolean,
    scenario: Scenario,
    assumed: Set<FormField>,
    crosses: Boolean,
    onEdit: (Scenario, FormField) -> Unit,
    onConfirmAll: () -> Unit,
    onBack: () -> Unit,
) {
    val walker = scenario.other == RoadUserKind.PEDESTRIAN
    Column(
        modifier = Modifier.width(520.dp).background(PanelColor, RoundedCornerShape(28.dp)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(if (fromStory) "What Both Seats understood" else "The scene", fontSize = 20.sp)
        Text(
            if (fromStory) "Tap a detail to change it. Guesses are marked until you change or confirm them."
            else "Tap a detail to change it, or press Tell a story to describe your own.",
            fontSize = 14.sp,
        )

        Detail("The car", movementLabel(scenario.yourMovement), FormField.CAR_MOVEMENT in assumed) {
            onEdit(scenario.copy(yourMovement = next(scenario.yourMovement)), FormField.CAR_MOVEMENT)
        }
        Detail("At the junction", stopLabel(scenario.carStop), FormField.CAR_STOP in assumed) {
            val stop = CarStop.entries[(scenario.carStop.ordinal + 1) % CarStop.entries.size]
            // A car rolling through a stop goes slowly unless the story gave its speed.
            val speed = if (stop == CarStop.ROLLED && FormField.CAR_SPEED in assumed) DEFAULT_CAR_ROLLING_KMH else scenario.yourSpeedKmh
            onEdit(scenario.copy(carStop = stop, yourSpeedKmh = speed), FormField.CAR_STOP)
        }
        Detail("Who else", if (walker) "Someone on foot" else "Someone on a bike", FormField.ROAD_USER in assumed) {
            val kind = if (walker) RoadUserKind.CYCLIST else RoadUserKind.PEDESTRIAN
            // Keep the other speed sensible for the new road user unless the story gave it.
            val speed = if (FormField.OTHER_SPEED in assumed || scenario.otherSpeedKmh > 15.0 && kind == RoadUserKind.PEDESTRIAN) {
                if (kind == RoadUserKind.PEDESTRIAN) DEFAULT_PEDESTRIAN_KMH else DEFAULT_CYCLIST_KMH
            } else scenario.otherSpeedKmh
            onEdit(scenario.copy(other = kind, otherSpeedKmh = speed), FormField.ROAD_USER)
        }
        Detail("They came", approachLabel(scenario.otherApproach), FormField.CAME_FROM in assumed) {
            onEdit(scenario.copy(otherApproach = next(scenario.otherApproach)), FormField.CAME_FROM)
        }
        val obj = scenario.streetObjects.firstOrNull()
        Detail("On the street", streetLabel(obj?.type, obj?.side), FormField.STREET_OBJECT in assumed, guessText = "size and spot estimated") {
            val options = listOf(StreetObjectType.NONE to Side.LEFT) +
                listOf(StreetObjectType.PARKED_CAR, StreetObjectType.PARKED_VAN, StreetObjectType.HEDGE_OR_WALL)
                    .flatMap { t -> listOf(t to Side.LEFT, t to Side.RIGHT) }
            val cur = options.indexOfFirst { it.first == (obj?.type ?: StreetObjectType.NONE) && (obj == null || it.second == obj.side) }
            val (t, side) = options[(cur + 1) % options.size]
            onEdit(scenario.withStreetObject(t, side), FormField.STREET_OBJECT)
        }
        if (obj != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("How far back from the corner: %.0f m".format(obj.back), fontSize = 15.sp)
                Slider(
                    value = obj.back.toFloat(),
                    onValueChange = { onEdit(scenario.withStreetObject(obj.type, obj.side, Math.round(it).toDouble()), FormField.STREET_OBJECT) },
                    valueRange = 0f..10f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (!crosses) {
            Text("With these choices their paths don't cross. Change what the car did or where they came from.", fontSize = 15.sp)
        }

        if (scenario.carStop == CarStop.STOPPED) {
            // A stopped car has no cruising speed: it pulls away, and how hard is an estimate.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Car: set off from a stop")
                GuessTag("pull-away estimated")
            }
        } else SpeedRow(
            label = "Car speed",
            value = scenario.yourSpeedKmh,
            guess = FormField.CAR_SPEED in assumed,
            range = 5f..60f,
        ) { onEdit(scenario.copy(yourSpeedKmh = it), FormField.CAR_SPEED) }
        SpeedRow(
            label = if (walker) "Walking speed" else "Bike speed",
            value = scenario.otherSpeedKmh,
            guess = FormField.OTHER_SPEED in assumed,
            range = if (walker) 2f..12f else 5f..35f,
        ) { onEdit(scenario.copy(otherSpeedKmh = it), FormField.OTHER_SPEED) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onBack) { Text(if (fromStory) "Back to my story" else "Tell a story") }
            if (assumed.isNotEmpty()) Button(onClick = onConfirmAll) { Text("The guesses are right") }
        }
    }
}

@Composable
private fun Detail(label: String, value: String, guess: Boolean, guessText: String = "guess", onTap: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, modifier = Modifier.width(110.dp))
        Button(onClick = onTap) { Text(value) }
        if (guess) GuessTag(guessText)
    }
}

@Composable
private fun SpeedRow(label: String, value: Double, guess: Boolean, range: ClosedFloatingPointRange<Float>, onChange: (Double) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("$label: %.0f km/h (%.0f mph)".format(value, value / 1.609))
            if (guess) GuessTag()
        }
        Slider(
            value = value.toFloat().coerceIn(range),
            onValueChange = { onChange(Math.round(it).toDouble()) },
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun GuessTag(text: String = "guess") {
    Text(
        text,
        fontSize = 13.sp,
        modifier = Modifier.background(GuessTint, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

private fun movementLabel(m: Movement) = when (m) {
    Movement.STRAIGHT -> "Went straight on"
    Movement.LEFT -> "Turned left"
    Movement.RIGHT -> "Turned right"
}

private fun streetLabel(t: StreetObjectType?, side: Side?): String {
    if (t == null || t == StreetObjectType.NONE) return "Nothing in the way"
    val where = if (side == Side.LEFT) "on your left" else "on your right"
    return "${t.label.replaceFirstChar { it.uppercase() }}, $where"
}

private fun stopLabel(s: CarStop) = when (s) {
    CarStop.STOPPED -> "Stopped, then went"
    CarStop.ROLLED -> "Rolled through a stop"
    CarStop.NO_STOP -> "Didn't stop"
}

private fun approachLabel(a: OtherApproach) = when (a) {
    OtherApproach.FROM_LEFT -> "From the car's left"
    OtherApproach.FROM_RIGHT -> "From the car's right"
    OtherApproach.ONCOMING -> "Towards the car"
    OtherApproach.SAME_DIRECTION -> "Alongside, same way"
}

private fun next(m: Movement) = Movement.entries[(m.ordinal + 1) % Movement.entries.size]
private fun next(a: OtherApproach) = OtherApproach.entries[(a.ordinal + 1) % OtherApproach.entries.size]

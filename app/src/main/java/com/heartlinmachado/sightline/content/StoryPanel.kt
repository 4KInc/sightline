package com.heartlinmachado.sightline.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heartlinmachado.sightline.core.StoryResult
import com.heartlinmachado.sightline.core.toResult
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import kotlinx.coroutines.launch

/** Light, nearly opaque card so panel text stays readable over any room. */
val PanelColor = Color(0xF2F3F4F6)

/** Example stories for trying the app without typing on a headset keyboard. */
val EXAMPLE_STORIES = listOf(
    "Was pulling out from the stop sign going straight and a guy on a bike just appeared from the left, came out from behind my pillar, I braked hard.",
    "On my bike going straight, a car coming toward me turned left right across me. The driver never looked.",
    "I rolled through the stop going straight and a woman crossing from my left stepped right in front of me.",
)

private sealed interface StoryStatus {
    data object Idle : StoryStatus
    data object Sending : StoryStatus
    data class Asking(val question: String) : StoryStatus
    data class TurnedDown(val reason: String) : StoryStatus
    data class Failed(val message: String) : StoryStatus
    data object Built : StoryStatus
}

/**
 * Where the user tells what happened. The story goes to the relay, the filled-in form is
 * checked in code, and either a scene is built, one question is asked, or the app says
 * plainly why it can't show this one.
 */
@Composable
fun StoryPanel(
    story: String,
    onStory: (String) -> Unit,
    autoStory: String? = null,
    onShowDetails: (() -> Unit)? = null,
    onScene: (StoryResult.Ready) -> Unit,
) {
    var answer by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<StoryStatus>(StoryStatus.Idle) }
    var example by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    fun send(text: String = story, question: String? = null, reply: String? = null) {
        if (text.isBlank()) return
        status = StoryStatus.Sending
        scope.launch {
            status = try {
                when (val r = RelayClient.read(text, question, reply).toResult()) {
                    is StoryResult.Ready -> { onScene(r); StoryStatus.Built }
                    is StoryResult.Ask -> { answer = ""; StoryStatus.Asking(r.question) }
                    is StoryResult.NotSupported -> StoryStatus.TurnedDown(r.reason)
                }
            } catch (e: RelayClient.RelayException) {
                StoryStatus.Failed(e.message ?: "Something went wrong.")
            }
        }
    }

    // Debug builds only: lets a test send a story without the headset keyboard.
    androidx.compose.runtime.LaunchedEffect(autoStory) {
        if (autoStory != null) { onStory(autoStory); send(autoStory) }
    }

    Column(
        modifier = Modifier.width(520.dp).background(PanelColor, RoundedCornerShape(28.dp)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("What happened?", fontSize = 22.sp)
        Text("Describe the near miss in your own words: what you were doing and where they came from.")
        TextField(
            value = story,
            onValueChange = { onStory(it); if (status !is StoryStatus.Sending) status = StoryStatus.Idle },
            placeholder = { Text("I was turning left at the stop sign when a cyclist…") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { send() }, enabled = story.isNotBlank() && status !is StoryStatus.Sending) {
                Text("Show me")
            }
            Button(onClick = {
                onStory(EXAMPLE_STORIES[example % EXAMPLE_STORIES.size])
                example++
                status = StoryStatus.Idle
            }) { Text("Use an example") }
            if (onShowDetails != null) Button(onClick = onShowDetails) { Text("Scene details") }
        }

        // Fixed-height area so the panel doesn't need to grow when a question appears.
        Column(modifier = Modifier.height(170.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val s = status) {
            StoryStatus.Idle -> {}
            StoryStatus.Sending -> Text("Reading your story…")
            is StoryStatus.Asking -> {
                Text(s.question, fontSize = 20.sp)
                TextField(
                    value = answer,
                    onValueChange = { answer = it },
                    placeholder = { Text("Your answer") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { send(question = s.question, reply = answer) }, enabled = answer.isNotBlank()) { Text("Answer") }
            }
            is StoryStatus.TurnedDown -> Text("Sightline can't show this one yet. ${s.reason}")
            is StoryStatus.Failed -> Text(s.message)
            StoryStatus.Built -> Text("Here's the scene.")
        }
        }

        Text(
            "Your story is sent to Anthropic's Claude to build the scene. Sightline doesn't save it.",
            fontSize = 14.sp,
        )
    }
}

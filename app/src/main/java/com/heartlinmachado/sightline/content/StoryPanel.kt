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

/** A bundled example: its story, and the story reader's saved answer so it works offline. */
data class Example(val label: String, val story: String, val form: Map<*, *>)

/** Loads the bundled examples (assets/examples.json). */
fun loadExamples(ctx: android.content.Context): List<Example> = runCatching {
    val root = com.heartlinmachado.sightline.core.MiniJson.parse(ctx.assets.open("examples.json").bufferedReader().use { it.readText() }) as Map<*, *>
    (root["examples"] as List<*>).map { e -> e as Map<*, *>; Example(e["label"] as String, e["story"] as String, e["form"] as Map<*, *>) }
}.getOrDefault(emptyList())

private sealed interface StoryStatus {
    data object Idle : StoryStatus
    data object Sending : StoryStatus
    data class Listening(val seconds: Int) : StoryStatus
    data object Hearing : StoryStatus
    data object Heard : StoryStatus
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
    autoVoiceFile: String? = null,
    onShowDetails: (() -> Unit)? = null,
    onScene: (StoryResult.Ready) -> Unit,
) {
    var answer by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<StoryStatus>(StoryStatus.Idle) }
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val examples = remember { loadExamples(ctx) }
    var stopListening by remember { mutableStateOf(false) }
    val busy = status is StoryStatus.Sending || status is StoryStatus.Listening || status is StoryStatus.Hearing

    /** Records the story out loud, sends it for speech-to-text, and adds the words to the text box. */
    fun speak(debugFile: String? = null) {
        if (busy) return
        scope.launch {
            val pcm: ByteArray = try {
                if (debugFile != null) {
                    // Debug builds only: a recorded clip stands in for the microphone.
                    status = StoryStatus.Listening(0)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { java.io.File(debugFile).readBytes() }
                } else {
                    fun granted() = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (!granted()) {
                        (ctx as? android.app.Activity)?.requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 8)
                        repeat(60) { if (!granted()) kotlinx.coroutines.delay(500) }
                    }
                    if (!granted()) { status = StoryStatus.Failed("Both Seats needs the microphone to hear your story. You can type it instead."); return@launch }
                    stopListening = false
                    status = StoryStatus.Listening(0)
                    VoiceRecorder.record(shouldStop = { stopListening }) { status = StoryStatus.Listening(it) }
                }
            } catch (e: Exception) {
                status = StoryStatus.Failed("The microphone isn't working. You can type the story instead.")
                return@launch
            }
            if (pcm.size < VoiceRecorder.RATE) { status = StoryStatus.Failed("That was too short to hear. Tap Speak and tell the story."); return@launch }
            status = StoryStatus.Hearing
            status = try {
                val heard = RelayClient.transcribe(pcm, VoiceRecorder.RATE)
                if (heard.isBlank()) StoryStatus.Failed("Both Seats didn't catch any words. Try again a little closer, or type it.")
                else { onStory(listOf(story.trim(), heard).filter { it.isNotEmpty() }.joinToString(" ")); StoryStatus.Heard }
            } catch (e: RelayClient.RelayException) {
                StoryStatus.Failed(e.message ?: "Something went wrong.")
            }
        }
    }

    fun send(text: String = story, question: String? = null, reply: String? = null) {
        if (text.isBlank()) return
        status = StoryStatus.Sending
        // An example sent exactly as written uses its saved answer, so it works without a connection.
        val saved = examples.firstOrNull { it.story == text.trim() && question == null }
        scope.launch {
            status = try {
                val form = saved?.let { com.heartlinmachado.sightline.core.StoryForm.fromMap(it.form) } ?: RelayClient.read(text, question, reply)
                when (val r = form.toResult()) {
                    is StoryResult.Ready -> { onScene(r); StoryStatus.Built }
                    is StoryResult.Ask -> { answer = ""; StoryStatus.Asking(r.question) }
                    is StoryResult.NotSupported -> StoryStatus.TurnedDown(r.reason)
                }
            } catch (e: RelayClient.RelayException) {
                StoryStatus.Failed(e.message ?: "Something went wrong.")
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(autoVoiceFile) { if (autoVoiceFile != null) speak(autoVoiceFile) }

    // Debug builds only: lets a test send a story without the headset keyboard.
    androidx.compose.runtime.LaunchedEffect(autoStory) {
        if (autoStory != null) { onStory(autoStory); send(autoStory) }
    }

    Column(
        modifier = Modifier.width(520.dp).background(PanelColor, RoundedCornerShape(28.dp)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("What happened?", fontSize = 22.sp)
        Text("Say or type what happened: what you were doing and where they came from.")
        TextField(
            value = story,
            onValueChange = { onStory(it); if (!busy) status = StoryStatus.Idle },
            placeholder = { Text("I was turning left at the stop sign when a cyclist…") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val listening = status is StoryStatus.Listening
            Button(onClick = { if (listening) stopListening = true else speak() },
                enabled = listening || !busy) {
                Text(if (listening) "Stop" else "Speak")
            }
            Button(onClick = { send() }, enabled = story.isNotBlank() && !busy) {
                Text("Show me")
            }
            if (onShowDetails != null) Button(onClick = onShowDetails) { Text("Scene details") }
        }
        if (examples.isNotEmpty()) {
            Text("Or try an example:", fontSize = 15.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (e in examples) Button(onClick = { if (!busy) { onStory(e.story); send(e.story) } }, enabled = !busy) { Text(e.label, fontSize = 14.sp) }
            }
        }

        // Fixed-height area so the panel doesn't need to grow when a question appears.
        Column(modifier = Modifier.height(170.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val s = status) {
            StoryStatus.Idle -> {}
            StoryStatus.Sending -> Text("Reading your story…")
            is StoryStatus.Listening -> Text("Listening… ${s.seconds} s. Tap Stop when you're done.", fontSize = 20.sp)
            StoryStatus.Hearing -> Text("Writing down what you said…")
            StoryStatus.Heard -> Text("Here's what Both Seats heard. Fix anything that's wrong, then tap Show me.")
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
            is StoryStatus.TurnedDown -> Text("Both Seats can't show this one yet. ${s.reason}")
            is StoryStatus.Failed -> Text(s.message)
            StoryStatus.Built -> Text("Here's the scene.")
        }
        }

        Text(
            "If you speak, the recording goes to Google's speech-to-text to write it down. The story goes to Anthropic's Claude to build the scene. Both Seats saves neither.",
            fontSize = 14.sp,
        )
    }
}

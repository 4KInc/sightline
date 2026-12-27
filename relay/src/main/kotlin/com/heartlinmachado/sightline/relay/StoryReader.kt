package com.heartlinmachado.sightline.relay

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import com.heartlinmachado.sightline.core.MiniJson
import com.heartlinmachado.sightline.core.StoryForm

/** The model the relay uses to read stories. */
const val STORY_MODEL = "claude-opus-5-5"

private val SYSTEM_PROMPT = """
You read short, informal accounts of near misses between a car and a cyclist or a pedestrian at a road junction, and fill in a fixed form so an app can rebuild the moment in 3D.

Traffic drives on the right (United States). The driver sits on the left; "passenger side" means right and "driver side" means left.

How to fill the form:
- Work out who is telling the story. "I was riding", "on my bike" means the teller is the cyclist; "walking", "crossing on foot" means the pedestrian; otherwise usually the driver.
- car_movement is what the car did, seen from inside the car, whoever tells the story. A car that "turned across" an oncoming cyclist turned left; a car that came up behind a cyclist and cut across them at the corner turned right.
- came_from is where the other party came from as the teller saw it while approaching: for a driver, where the cyclist or pedestrian came from; for a cyclist or pedestrian, where the car came from. ONCOMING means heading towards the teller from across the junction; SAME_DIRECTION means travelling the same way as the teller (alongside or behind).
- People correct themselves mid-sentence ("from the left, sorry, the passenger side"). Use the corrected version.
- Only fill what the story supports. Put a field in "stated" only if the story says it or makes it plain. If where the other party came from is not given, set came_from to UNKNOWN and write one short question that would settle it (and anything else essential, in the same question).
- car_stop: STOPPED if the story says or clearly implies the car stopped and then set off ("pulling out from the stop sign", "stopped, looked, pulled out"); ROLLED if the driver went through a stop without fully stopping ("rolled through the stop"); NO_STOP if the car had no stop or the story says it didn't stop ("didn't stop", "no stop sign on my side"); UNKNOWN if the story doesn't say. Put CAR_STOP in "stated" only for STOPPED, ROLLED or NO_STOP that the story supports.
- street_object: a parked car, a parked van, or a hedge or wall that the story says was in the way or that someone came out from behind. NONE if none is mentioned. street_object_side is which side of the CAR it was on as the driver approached: for a driver teller that is their own left or right (use the corrected version if they correct themselves); otherwise UNKNOWN unless the story makes it plain.
- Speeds: convert mph to km/h (1 mph = 1.609 km/h). Leave null if not given.
- Set usable to false, with a short reason in not_supported, when the story is not one car and one cyclist or pedestrian at an ordinary crossroads or T-junction: roundabouts, two cars, car parks, motorways, or no near miss at all.
- The summary is one plain sentence in the teller's voice. Do not judge who was at fault.
""".trim()

class StoryReader(
    private val client: AnthropicClient = AnthropicOkHttpClient.fromEnv(),
) {
    private val schema: BetaJsonOutputFormat.Schema = run {
        val b = BetaJsonOutputFormat.Schema.builder()
        (MiniJson.parse(StoryForm.SCHEMA_JSON) as Map<*, *>).forEach { (k, v) ->
            b.putAdditionalProperty(k as String, JsonValue.from(v))
        }
        b.build()
    }

    /** Raw JSON form text for a story, optionally with the teller's answer to one follow-up question. */
    fun readJson(story: String, question: String? = null, answer: String? = null): String {
        val user = buildString {
            append("Story:\n").append(story.trim())
            if (question != null && answer != null) {
                append("\n\nThe app asked: ").append(question.trim())
                append("\nThey answered: ").append(answer.trim())
            }
        }
        val params = MessageCreateParams.builder()
            .model(STORY_MODEL)
            .maxTokens(16000L)
            .system(SYSTEM_PROMPT)
            .outputConfig(
                BetaOutputConfig.builder()
                    .effort(BetaOutputConfig.Effort.MEDIUM)
                    .format(BetaJsonOutputFormat.builder().schema(schema).build())
                    .build()
            )
            // If a safety classifier declines, the server retries on a suitable fallback model.
            .fallbacksDefault()
            .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
            .addUserMessage(user)
            .build()

        val msg = client.beta().messages().create(params)
        val stop = msg.stopReason().orElse(null)
        if (stop == BetaStopReason.REFUSAL) throw StoryReadException("The model declined to read this story.")
        if (stop == BetaStopReason.MAX_TOKENS) throw StoryReadException("The model's answer was cut off.")
        val text = msg.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")
        if (text.isBlank()) throw StoryReadException("The model returned no form.")
        return text
    }

    fun read(story: String, question: String? = null, answer: String? = null): StoryForm =
        StoryForm.fromJson(readJson(story, question, answer))
}

class StoryReadException(message: String) : RuntimeException(message)

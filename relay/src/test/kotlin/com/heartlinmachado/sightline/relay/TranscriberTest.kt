package com.heartlinmachado.sightline.relay

import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriberTest {
    @Test fun joinsBestAlternativeOfEachResult() {
        val json = """{"results":[{"alternatives":[{"transcript":"I was turning left ","confidence":0.9},{"transcript":"I was turning lift"}]},{"alternatives":[{"transcript":" and a cyclist came from the right."}]}]}"""
        assertEquals("I was turning left and a cyclist came from the right.", Transcriber.parseTranscript(json))
    }

    @Test fun silenceGivesEmptyText() {
        assertEquals("", Transcriber.parseTranscript("{}"))
        assertEquals("", Transcriber.parseTranscript("""{"totalBilledTime":"1s"}"""))
    }
}

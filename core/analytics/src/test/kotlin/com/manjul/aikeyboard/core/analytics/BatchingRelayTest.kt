/*
 * Copyright (C) 2026 AI Keyboard contributors
 * Licensed under the Apache License, Version 2.0
 */

package com.manjul.aikeyboard.core.analytics

import com.manjul.aikeyboard.ime.policy.PolicyDecision
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class BatchingRelayTest {
    private class Recorder : AnalyticsSink {
        val flushed = mutableListOf<AnalyticsEvent>()
        override fun log(event: AnalyticsEvent) { flushed += event }
    }

    private fun TestScope.relay(
        sink: AnalyticsSink,
        optOut: () -> Boolean = { false },
        policy: () -> PolicyDecision? = { null },
    ) = BatchingRelay(sink, { currentTime }, this, optOut, policy)

    @Test fun batchesIntoOneFlushAtSixtySeconds() = runTest {
        val sink = Recorder()
        val relay = relay(sink)
        relay.log(EventCatalog.onboardingStart(OnboardingSource.LAUNCHER))
        advanceTimeBy(5_000)
        relay.log(EventCatalog.onboardingStepView(OnboardingStep.ONE))
        advanceTimeBy(5_000)
        relay.log(EventCatalog.onboardingStepView(OnboardingStep.TWO))
        advanceTimeBy(49_000) // t = 59 s
        assertEquals(0, sink.flushed.size)
        advanceTimeBy(1_001)
        assertEquals(3, sink.flushed.size)
        advanceTimeBy(120_000)
        assertEquals(3, sink.flushed.size)
    }

    @Test fun nextEventAfterFlushStartsNewBatch() = runTest {
        val sink = Recorder()
        val relay = relay(sink)
        relay.log(EventCatalog.privacyPrivateAppAdd())
        advanceTimeBy(60_001)
        relay.log(EventCatalog.privacyPrivateAppAdd())
        advanceTimeBy(59_000)
        assertEquals(1, sink.flushed.size)
        advanceTimeBy(1_100)
        assertEquals(2, sink.flushed.size)
    }

    @Test fun onLoggedSeesPassingEventsAtOnceAndNeverOptedOutOnes() = runTest {
        val sink = Recorder()
        val seen = mutableListOf<String>()
        var out = false
        val relay = BatchingRelay(sink, { currentTime }, this, { out }, { null }, onLogged = { seen += it.name })
        relay.log(EventCatalog.privacyPrivateAppAdd())
        assertEquals(listOf("privacy_private_app_add"), seen) // before the 60 s flush
        assertEquals(0, sink.flushed.size)
        out = true
        relay.log(EventCatalog.deleteData())
        assertEquals(1, seen.size)
    }

    @Test fun aThrowingOnLoggedDoesNotDropTheEvent() = runTest {
        val sink = Recorder()
        val relay = BatchingRelay(sink, { currentTime }, this, { false }, { null }, onLogged = { error("boom") })
        relay.log(EventCatalog.privacyPrivateAppAdd())
        advanceTimeBy(61_000)
        assertEquals(1, sink.flushed.size)
    }

    @Test fun optOutDropsEverything() = runTest {
        val sink = Recorder()
        var out = true
        val relay = relay(sink, optOut = { out })
        relay.log(EventCatalog.privacyPrivateAppAdd())
        advanceTimeBy(61_000)
        assertEquals(0, sink.flushed.size)
        out = false
        relay.log(EventCatalog.privacyPrivateAppAdd())
        out = true // opts out before the flush
        advanceTimeBy(61_000)
        assertEquals(0, sink.flushed.size)
    }

    @Test fun minimalPolicyOnlyPassesSensitiveSessionStart() = runTest {
        val sink = Recorder()
        val relay = relay(sink, policy = { PolicyDecision.Locked })
        relay.log(EventCatalog.imeSessionStart("en", false))
        relay.log(EventCatalog.voiceSessionStart("en", VoiceEngine.WHISPER))
        relay.log(EventCatalog.imeSessionStart("en", true))
        advanceTimeBy(61_000)
        assertEquals(listOf(EventCatalog.imeSessionStart("en", true)), sink.flushed)
    }

    @Test fun flushNowSendsImmediatelyAndCancelsSchedule() = runTest {
        val sink = Recorder()
        val relay = relay(sink)
        relay.log(EventCatalog.privacyPrivateAppAdd())
        relay.flushNow()
        assertEquals(1, sink.flushed.size)
        advanceTimeBy(61_000)
        assertEquals(1, sink.flushed.size)
    }

    @Test fun manualFlushDoesNotOpenSubMinuteWindow() = runTest {
        val sink = Recorder()
        val relay = relay(sink)
        relay.log(EventCatalog.privacyPrivateAppAdd())
        relay.flushNow() // t = 0
        advanceTimeBy(10_000)
        relay.log(EventCatalog.privacyPrivateAppAdd())
        advanceTimeBy(59_000) // t = 69 s
        assertEquals(1, sink.flushed.size)
        advanceTimeBy(1_100)
        assertEquals(2, sink.flushed.size)
    }

    @Test fun normalFieldEventSurvivesAFlushInASensitiveField() = runTest {
        val sink = Recorder()
        var minimal = false
        val relay = relay(sink, policy = { if (minimal) PolicyDecision.Locked else null })
        relay.log(EventCatalog.voiceSessionStart("en", VoiceEngine.WHISPER))
        minimal = true // the user moved into a password field before the flush
        advanceTimeBy(61_000)
        assertEquals(listOf(EventCatalog.voiceSessionStart("en", VoiceEngine.WHISPER)), sink.flushed)
    }

    @Test fun sensitiveFieldEventStaysFilteredAfterLeavingTheField() = runTest {
        val sink = Recorder()
        var minimal = true
        val relay = relay(sink, policy = { if (minimal) PolicyDecision.Locked else null })
        relay.log(EventCatalog.voiceSessionStart("en", VoiceEngine.WHISPER))
        minimal = false // back in a normal field before the flush
        relay.log(EventCatalog.privacyPrivateAppAdd())
        advanceTimeBy(61_000)
        assertEquals(listOf(EventCatalog.privacyPrivateAppAdd()), sink.flushed)
    }
}

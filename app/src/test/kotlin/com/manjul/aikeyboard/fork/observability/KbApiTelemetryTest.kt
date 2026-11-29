/*
 * Copyright (C) 2026 AI Keyboard contributors
 * Licensed under the Apache License, Version 2.0
 */

package com.manjul.aikeyboard.fork.observability

import com.manjul.aikeyboard.core.analytics.AnalyticsEvent
import com.manjul.aikeyboard.core.common.Diagnostics
import com.manjul.aikeyboard.core.common.NonFatalReporter
import com.manjul.aikeyboard.core.network.KbApiCall
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class KbApiTelemetryTest {
    private val keys = linkedMapOf<String, String>()
    private val crumbs = mutableListOf<String>()
    private val reports = mutableListOf<String>()
    private val events = mutableListOf<AnalyticsEvent>()

    private val telemetry = KbApiTelemetry(
        diagnostics = {
            object : Diagnostics {
                override fun breadcrumb(label: String) {
                    crumbs += label
                }

                override fun setKey(key: String, value: String) {
                    keys[key] = value
                }
            }
        },
        reporter = {
            object : NonFatalReporter {
                override fun report(area: String, error: Throwable) {
                    reports += area
                }
            }
        },
        log = { events += it },
    )

    private fun call(status: Int, code: String? = null, id: String? = "req-12345678") =
        KbApiCall("v1/rewrite", status, code, latencyMs = 120, requestId = id)

    @Test
    fun `a success only updates the keys`() {
        telemetry.onCall(call(200))
        assertEquals("v1/rewrite", keys[KbApiTelemetry.KEY_ROUTE])
        assertEquals("200", keys[KbApiTelemetry.KEY_STATUS])
        assertEquals("req-12345678", keys[KbApiTelemetry.KEY_REQUEST_ID])
        assertTrue(crumbs.isEmpty() && reports.isEmpty() && events.isEmpty())
    }

    @Test
    fun `a server error is a breadcrumb, an event and a non-fatal`() {
        telemetry.onCall(call(503, "internal"))
        assertEquals(listOf("kbapi v1/rewrite 503 internal"), crumbs)
        assertEquals(listOf("kbapi_v1_rewrite_503_internal"), reports)
        assertEquals("kbapi_error", events.single().name)
        assertEquals(mapOf("route" to "v1/rewrite", "status" to 503, "code" to "internal"), events.single().params)
    }

    @Test
    fun `quota is not an event or a non-fatal`() {
        telemetry.onCall(call(402, "quota"))
        assertTrue(events.isEmpty())
        assertTrue(reports.isEmpty())
        assertEquals(1, crumbs.size)
    }

    @Test
    fun `a call without a request id clears the key`() {
        telemetry.onCall(call(200))
        telemetry.onCall(call(0, "offline", id = null))
        assertEquals("-", keys[KbApiTelemetry.KEY_REQUEST_ID])
        assertEquals("0", keys[KbApiTelemetry.KEY_STATUS])
    }

    @Test
    fun `offline, rate limits and refusals are events but not non-fatals`() {
        telemetry.onCall(call(0, "offline", id = null))
        telemetry.onCall(call(429, "rate_limited"))
        telemetry.onCall(call(451, "refused"))
        assertEquals(3, events.size)
        assertTrue(reports.isEmpty())
    }

    @Test
    fun `the spend breaker and a busy provider are events but not non-fatals`() {
        telemetry.onCall(call(503, "ai_paused"))
        telemetry.onCall(call(503, "overloaded"))
        assertEquals(2, events.size)
        assertTrue(reports.isEmpty())
    }

    @Test
    fun `auth problems and bad requests are non-fatals`() {
        telemetry.onCall(call(401, "app_check"))
        telemetry.onCall(call(400, "bad_request"))
        telemetry.onCall(call(400, "too_long"))
        assertEquals(listOf("kbapi_v1_rewrite_401_app_check", "kbapi_v1_rewrite_400_bad_request"), reports)
    }
}

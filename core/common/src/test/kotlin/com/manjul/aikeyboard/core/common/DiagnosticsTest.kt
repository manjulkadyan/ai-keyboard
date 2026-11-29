/*
 * Copyright (C) 2026 AI Keyboard contributors
 * Licensed under the Apache License, Version 2.0
 */

package com.manjul.aikeyboard.core.common

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class DiagnosticsTest {
    @Test fun sanitizeKeepsIdentifiersOnly() {
        assertEquals("kbapi v1/rewrite 503 ai_paused", Diagnostics.sanitize("kbapi v1/rewrite 503 ai_paused"))
        assertEquals("hello", Diagnostics.sanitize("he\"llo\n"))
        assertEquals("", Diagnostics.sanitize("ہیلو"))
        assertEquals(Diagnostics.MAX_VALUE, Diagnostics.sanitize("a".repeat(500)).length)
    }

    @Test fun keysAreSnakeCase() {
        assertTrue(Diagnostics.isValidKey("kbapi_last_request_id"))
        assertFalse(Diagnostics.isValidKey("Bad Key"))
        assertFalse(Diagnostics.isValidKey("k".repeat(41)))
        assertFalse(Diagnostics.isValidKey(""))
    }
}

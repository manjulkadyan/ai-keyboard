/*
 * Copyright (C) 2026 AI Keyboard contributors
 * Licensed under the Apache License, Version 2.0
 */

package com.manjul.aikeyboard.core.common

/**
 * Crash-report context: breadcrumbs (the steps before a crash) and custom keys. Every value is a fixed label or a
 * closed code chosen by the caller, never user content (TRD §11.6 "No user content", PC-10). Implementations
 * still pass each value through [sanitize], so a wrong caller cannot leak more than a short identifier.
 */
interface Diagnostics {
    /** Adds one breadcrumb, for example `ev:ai_request` or `kbapi v1/rewrite 503 ai_paused`. */
    fun breadcrumb(label: String)

    /** Sets a custom key that later crash and non-fatal reports carry. */
    fun setKey(key: String, value: String)

    companion object {
        private val KEY = Regex("^[a-z][a-z0-9_]{0,39}$")
        private val UNSAFE = Regex("[^A-Za-z0-9_.:/=\\- ]")
        const val MAX_VALUE = 100

        /** True when [key] is a snake_case key of at most 40 characters. */
        fun isValidKey(key: String): Boolean = KEY.matches(key)

        /** Drops every character outside a small identifier set and caps the length. */
        fun sanitize(value: String): String = UNSAFE.replace(value, "").take(MAX_VALUE)
    }
}

/** Drops everything. Used when Crashlytics is not configured or not started, and in tests. */
object NoopDiagnostics : Diagnostics {
    override fun breadcrumb(label: String) = Unit

    override fun setKey(key: String, value: String) = Unit
}

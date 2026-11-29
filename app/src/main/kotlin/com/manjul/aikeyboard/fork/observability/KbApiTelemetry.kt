/*
 * Copyright (C) 2026 AI Keyboard contributors
 * Licensed under the Apache License, Version 2.0
 */

package com.manjul.aikeyboard.fork.observability

import android.content.Context
import com.manjul.aikeyboard.appContext
import com.manjul.aikeyboard.core.analytics.AnalyticsEvent
import com.manjul.aikeyboard.core.analytics.EventCatalog
import com.manjul.aikeyboard.core.common.Diagnostics
import com.manjul.aikeyboard.core.common.NonFatalReporter
import com.manjul.aikeyboard.core.network.KbApiCall
import com.manjul.aikeyboard.core.network.KbApiObserver
import com.manjul.aikeyboard.firebaseGraph

/**
 * Turns each kb-api exchange into diagnostics (S7-obs), so a failure seen in the field can be matched to kb-api's
 * logs by its `X-Request-Id`:
 * - every call sets the Crashlytics keys `kbapi_last_route`, `kbapi_last_status` and `kbapi_last_request_id`;
 * - a failed call adds a breadcrumb and logs `kbapi_error` (quota, 402, already has `ai_quota_hit`);
 * - a call that points at a bug or a broken setup (5xx, 401, 403, 400 `bad_request`) is also a Crashlytics non-fatal.
 *   Being offline, timeouts, quota, rate limits, 503 `ai_paused` and 503 `overloaded` are normal and are not.
 *
 * Every value is closed (see [KbApiCall]). [diagnostics] and [reporter] drop calls until Crashlytics runs in the
 * process, so this is safe in the IME before consent. [log] goes through the consent-aware analytics relay.
 */
class KbApiTelemetry(
    private val diagnostics: () -> Diagnostics,
    private val reporter: () -> NonFatalReporter,
    private val log: (AnalyticsEvent) -> Unit,
) : KbApiObserver {
    override fun onCall(call: KbApiCall) {
        val diag = diagnostics()
        diag.setKey(KEY_ROUTE, call.route)
        diag.setKey(KEY_STATUS, call.status.toString())
        diag.setKey(KEY_REQUEST_ID, call.requestId ?: "-")
        if (call.isSuccess) return
        diag.breadcrumb(listOfNotNull("kbapi", call.route, call.status.toString(), call.errorCode).joinToString(" "))
        if (call.status != HTTP_PAYMENT_REQUIRED) log(EventCatalog.kbapiError(call.route, call.status, call.errorCode))
        if (isReportable(call)) {
            val area = listOfNotNull("kbapi", call.route.replace('/', '_'), call.status.toString(), call.errorCode)
                .joinToString("_")
            reporter().report(area, KbApiFailure())
        }
    }

    companion object {
        const val KEY_ROUTE = "kbapi_last_route"
        const val KEY_STATUS = "kbapi_last_status"
        const val KEY_REQUEST_ID = "kbapi_last_request_id"
        private const val HTTP_PAYMENT_REQUIRED = 402

        /** 503 codes that are a deliberate server state, not a fault (kill switch, spend breaker, provider busy). */
        private val EXPECTED_503 = setOf("ai_paused", "overloaded")

        /**
         * 5xx (except [EXPECTED_503]), 401, 403 and 400 `bad_request`: a server fault, an auth or App Check setup
         * problem, or a client bug. The spend breaker would otherwise turn every user's next call into a non-fatal;
         * kb-api's own alert covers it.
         */
        fun isReportable(call: KbApiCall): Boolean = when {
            call.status == 503 && call.errorCode in EXPECTED_503 -> false
            call.status >= 500 -> true
            call.status == 401 || call.status == 403 -> true
            call.status == 400 -> call.errorCode == "bad_request"
            else -> false
        }

        /** The app-wide instance over the Firebase graph and the analytics relay, all read lazily. */
        fun create(context: Context): KbApiTelemetry {
            val app = context.applicationContext
            return KbApiTelemetry(
                diagnostics = { app.firebaseGraph().value.diagnostics },
                reporter = { app.firebaseGraph().value.imeSafeReporter },
                log = { app.appContext().value.analytics.value.log(it) },
            )
        }
    }
}

/**
 * The non-fatal for a failed kb-api call. Crashlytics keeps only its class and stack; the area label (route,
 * status and code) and the `kbapi_last_*` keys say which call it was.
 */
class KbApiFailure : Exception()

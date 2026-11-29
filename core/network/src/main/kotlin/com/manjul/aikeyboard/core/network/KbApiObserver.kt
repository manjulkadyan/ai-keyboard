/*
 * Copyright (C) 2026 AI Keyboard contributors
 * Licensed under the Apache License, Version 2.0
 */

package com.manjul.aikeyboard.core.network

import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.UnknownHostException
import okhttp3.Interceptor
import okhttp3.Response

/**
 * One finished kb-api HTTP exchange, as diagnostics may see it. Every field is a closed value:
 * - [route]: one of [KbApiObserverInterceptor.ROUTES] or `other`, never the real path or query;
 * - [status]: the HTTP status, or 0 when no response arrived;
 * - [errorCode]: kb-api's `error` code from a non-2xx body (snake_case, at most 32 characters), or for status 0 the
 *   failure kind (`timeout`, `offline`, `io`); null otherwise;
 * - [requestId]: kb-api's `X-Request-Id` (a server-generated UUID), so a crash report can be matched to server logs;
 * - [latencyMs]: time to the response headers (for a stream, time to the first byte of the reply).
 *
 * No URL, header value other than the request id, body text or token ever reaches it.
 */
data class KbApiCall(
    val route: String,
    val status: Int,
    val errorCode: String?,
    val latencyMs: Long,
    val requestId: String?,
) {
    val isSuccess: Boolean get() = status in 200..299
}

/** Sees every kb-api exchange. Must be quick and must not throw; a throw is dropped. */
fun interface KbApiObserver {
    fun onCall(call: KbApiCall)
}

/**
 * Reports each kb-api exchange to [observer] and passes the response on untouched. Error bodies are only peeked
 * (at most [MAX_ERROR_PEEK] bytes) for the `error` code; nothing is logged here. A call the caller cancelled is not
 * reported.
 */
class KbApiObserverInterceptor(
    private val observer: KbApiObserver,
    private val nanoTime: () -> Long = System::nanoTime,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val route = routeOf(request.url.encodedPath)
        val start = nanoTime()
        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            if (!chain.call().isCanceled()) notify(KbApiCall(route, 0, failureKind(e), elapsed(start), null))
            throw e
        }
        val code = if (response.isSuccessful) null else errorCodeOf(response)
        val requestId = response.header(REQUEST_ID_HEADER)?.takeIf { REQUEST_ID.matches(it) }
        notify(KbApiCall(route, response.code, code, elapsed(start), requestId))
        return response
    }

    private fun elapsed(start: Long) = (nanoTime() - start) / 1_000_000

    private fun notify(call: KbApiCall) {
        runCatching { observer.onCall(call) }
    }

    companion object {
        const val REQUEST_ID_HEADER = "X-Request-Id"
        const val MAX_ERROR_PEEK = 512L

        /** kb-api routes the app calls (TRD §5.3), without the leading slash. */
        val ROUTES = listOf(
            "v1/rewrite", "v1/polish", "v1/quota", "v1/ai/report", "v1/entitlement/verify", "v1/entitlement",
            "v1/account/delete", "v1/dictionary",
        )

        private val REQUEST_ID = Regex("^[A-Za-z0-9-]{8,64}$")
        private val ERROR_CODE = Regex("\"error\"\\s*:\\s*\"([a-z_]{1,32})\"")

        /** The matching route label, or `other`. The base URL may carry a path prefix, so the suffix decides. */
        fun routeOf(encodedPath: String): String {
            val path = encodedPath.trimEnd('/')
            return ROUTES.firstOrNull { path == "/$it" || path.endsWith("/$it") } ?: "other"
        }

        internal fun failureKind(e: IOException): String = when (e) {
            is InterruptedIOException -> "timeout"
            is UnknownHostException, is ConnectException -> "offline"
            else -> "io"
        }

        private fun errorCodeOf(response: Response): String? {
            val body = runCatching { response.peekBody(MAX_ERROR_PEEK).string() }.getOrNull() ?: return null
            return ERROR_CODE.find(body)?.groupValues?.get(1)
        }
    }
}

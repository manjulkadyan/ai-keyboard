/*
 * Copyright (C) 2026 AI Keyboard contributors
 * Licensed under the Apache License, Version 2.0
 */

package com.manjul.aikeyboard.core.network

import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy

class KbApiObserverInterceptorTest {
    private lateinit var server: MockWebServer
    private val seen = mutableListOf<KbApiCall>()
    private val client by lazy { HttpClientFactory.create(observer = { seen += it }) }

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    private fun get(path: String): String =
        client.newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.body!!.string() }

    @Test
    fun `a success reports route, status and request id`() {
        server.enqueue(
            MockResponse().setBody("""{"ai_left_today":9}""")
                .setHeader("X-Request-Id", "3f2a6c1e-8b9d-4e7f-a1b2-c3d4e5f60718"),
        )
        assertEquals("""{"ai_left_today":9}""", get("/v1/quota"))
        val call = seen.single()
        assertEquals("v1/quota", call.route)
        assertEquals(200, call.status)
        assertNull(call.errorCode)
        assertEquals("3f2a6c1e-8b9d-4e7f-a1b2-c3d4e5f60718", call.requestId)
        assertTrue(call.isSuccess)
    }

    @Test
    fun `an error reports the closed code and leaves the body for the caller`() {
        val body = """{"error":"ai_paused"}"""
        server.enqueue(MockResponse().setResponseCode(503).setBody(body))
        assertEquals(body, get("/v1/rewrite"))
        assertEquals("ai_paused", seen.single().errorCode)
        assertEquals(503, seen.single().status)
    }

    @Test
    fun `a body that is not a kb-api error gives no code`() {
        server.enqueue(MockResponse().setResponseCode(502).setBody("<html>Bad gateway: user text here</html>"))
        get("/v1/polish")
        assertNull(seen.single().errorCode)
    }

    @Test
    fun `unknown paths and queries become other`() {
        server.enqueue(MockResponse().setBody("{}"))
        get("/v1/secret-path?text=hello")
        assertEquals("other", seen.single().route)
        assertEquals("v1/account/delete", KbApiObserverInterceptor.routeOf("/api/v1/account/delete"))
        assertEquals("v1/entitlement/verify", KbApiObserverInterceptor.routeOf("/v1/entitlement/verify"))
        assertEquals("v1/entitlement", KbApiObserverInterceptor.routeOf("/v1/entitlement/"))
    }

    @Test
    fun `a request id that is not identifier shaped is dropped`() {
        server.enqueue(MockResponse().setBody("{}").setHeader("X-Request-Id", "has spaces and; stuff"))
        get("/v1/quota")
        assertNull(seen.single().requestId)
    }

    @Test
    fun `a dropped connection reports status 0`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertFailsWith<IOException> { get("/v1/quota") }
        assertEquals(0, seen.single().status)
        assertEquals("io", seen.single().errorCode)
    }

    @Test
    fun `failure kinds are closed`() {
        assertEquals("timeout", KbApiObserverInterceptor.failureKind(InterruptedIOException()))
        assertEquals("offline", KbApiObserverInterceptor.failureKind(UnknownHostException("host")))
        assertEquals("io", KbApiObserverInterceptor.failureKind(IOException("x")))
    }

    @Test
    fun `a throwing observer does not break the call`() {
        val throwing = HttpClientFactory.create(observer = { error("boom") })
        server.enqueue(MockResponse().setBody("ok"))
        throwing.newCall(Request.Builder().url(server.url("/v1/quota")).build()).execute().use {
            assertEquals("ok", it.body!!.string())
        }
    }
}

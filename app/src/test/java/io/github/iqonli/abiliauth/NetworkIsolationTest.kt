// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth

import io.github.iqonli.abiliauth.network.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class NetworkIsolationTest {
    @Test fun separateLoginClientsNeverShareCookieJar()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            val a=LoginHttp();val b=LoginHttp()
            assertSame(a.client.connectionPool,b.client.connectionPool)
            assertNotSame(a.client.cookieJar,b.client.cookieJar)
            server.enqueue(MockResponse().addHeader("Set-Cookie","SESSDATA=account-a; Path=/").setBody("{\"code\":0}"))
            a.api.get(server.url("/login").toString());server.takeRequest()
            server.enqueue(MockResponse().setBody("{\"code\":0}"))
            b.api.get(server.url("/nav").toString());assertNull(server.takeRequest().getHeader("Cookie"))
            server.enqueue(MockResponse().setBody("{\"code\":0}"))
            a.api.get(server.url("/nav").toString());assertEquals("SESSDATA=account-a",server.takeRequest().getHeader("Cookie"))
        } finally {server.shutdown()}
    }
    @Test fun passwordAndTokenDoNotAppearInHttpErrors()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(403).setBody("password=secret"))
            val response=LoginHttp().api.get(server.url("/").toString())
            val error=runCatching {response.json()}.exceptionOrNull()
            assertEquals("请求失败 HTTP 403",error?.message)
            assertFalse(error.toString().contains("secret"))
        } finally {server.shutdown()}
    }
}

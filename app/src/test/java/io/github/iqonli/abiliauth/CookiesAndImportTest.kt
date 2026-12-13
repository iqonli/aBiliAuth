// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth

import io.github.iqonli.abiliauth.data.*
import io.github.iqonli.abiliauth.network.*
import io.github.iqonli.abiliauth.login.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class CookiesAndImportTest {
    @Test fun cookieValuesKeepEquals() { assertEquals("a=b==",parseCookieHeader("SESSDATA=a=b==; bili_jct=c").first().value) }
    @Test fun cookieDomainPathAndExpiryAreRespected() {
        val records=listOf(CookieRecord("root","a"),CookieRecord("path","b",path="/x"),CookieRecord("old","c",expiresAt=1),CookieRecord("foreign","d",domain="example.com"))
        assertEquals("path=b; root=a",cookieHeader(records,"https://api.bilibili.com/x/test".toHttpUrl()))
        assertEquals("root=a",cookieHeader(records,"https://api.bilibili.com/xyz".toHttpUrl()))
        assertEquals("foreign=d",cookieHeader(records,"https://bilibili.com.example.com/x".toHttpUrl()))
    }
    @Test fun sameNameCookiesDoNotCollapseAcrossDomains() {
        val merged=mergeCookies(listOf(CookieRecord("x","a",domain="api.bilibili.com")),listOf(CookieRecord("x","b",domain="passport.bilibili.com")))
        assertEquals(2,merged.size)
    }
    @Test fun expiredSetCookieRemovesOldRecord() {
        val old=listOf(CookieRecord("a","b"))
        assertTrue(mergeCookies(old,listOf(CookieRecord("a","",expiresAt=1))).isEmpty())
    }
    @Test fun piliplusJsonIsRecognized() {
        val c=CredentialImport.parse("""{"cookies":{"SESSDATA":"a=b","DedeUserID":"1"},"accessKey":"token","refresh":"refresh","type":[0,2]}""").single()
        assertEquals("a=b",c.cookies.first().value);assertEquals("android_hd",c.apps.single().platform);assertEquals("refresh",c.apps.single().refreshToken)
    }
    @Test fun bilipaiStoredSessionIsRecognized() {
        val c=CredentialImport.parse("""{"mid":1,"sessData":"sess","csrf":"csrf","accessToken":"t","accessTokenPlatform":"tv"}""").single()
        assertEquals(1L,c.mid);assertEquals("tv",c.apps.single().platform);assertEquals(3,c.cookies.size)
    }
    @Test fun structuredCookiesKeepMetadata() {
        val c=CredentialImport.parse("""{"cookies":[{"name":"SESSDATA","value":"x","domain":"passport.bilibili.com","path":"/login","hostOnly":true}]}""").single()
        assertEquals("/login",c.cookies.single().path);assertTrue(c.cookies.single().hostOnly)
    }
    @Test fun legacyCookieMapIsRecognized() { assertEquals("x",CredentialImport.parse("""{"SESSDATA":"x","bili_jct":"y"}""").single().cookies.first().value) }
    @Test fun encodedSignatureIsStable() {
        val signed=AppSignUtils.signForAndroidHdLogin(mapOf("username" to "a b","password" to "a+b="))
        assertEquals(signed,AppSignUtils.signForAndroidHdLogin(mapOf("password" to "a+b=","username" to "a b")))
        assertEquals("a%20b%2Bc%3D",AppSignUtils.percentEncode("a b+c="))
        assertEquals(32,signed.getValue("sign").length)
    }
    @Test fun uidMapAndSnakeCaseAliasesAreRecognized() {
        val c=CredentialImport.parse("""{"123":{"cookies":{"DedeUserID":"123","SESSDATA":"dummy"},"access_token":"dummy-token","refresh_token":"dummy-refresh","platform":"tv","type":[3],"unknown":{"ignored":true}}}""").single()
        assertEquals(123L,c.mid);assertEquals("tv",c.apps.single().platform);assertEquals("dummy-refresh",c.apps.single().refreshToken)
    }
    @Test fun mismatchingUidDoesNotPoisonOtherEntries() {
        val entries=CredentialImport.entries("""{"1":{"cookies":{"DedeUserID":"2","SESSDATA":"dummy"}},"3":{"cookies":{"DedeUserID":"3","SESSDATA":"dummy"}}}""")
        assertTrue(entries[0].isFailure);assertEquals(3L,entries[1].getOrThrow().mid)
    }
    @Test fun standaloneCookieArrayIsRecognized() {
        assertEquals("dummy",CredentialImport.parse("""[{"name":"SESSDATA","value":"dummy"}]""").single().cookies.single().value)
    }
    @Test fun tokenOnlyImportDoesNotInventCookies() {
        val c=CredentialImport.parse("""{"mid":1,"access_token":"dummy","extra":{"ignored":true}}""").single()
        assertTrue(c.cookies.isEmpty());assertEquals(1L,c.mid)
    }
}

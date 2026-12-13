// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth
import io.github.iqonli.abiliauth.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
class MultiCredentialTest {
    private class Disk: AccountPersistence {
        var state=AccountState()
        override fun read()=state
        override fun write(state: AccountState) {this.state=state}
    }
    @Test fun samePlatformDifferentTokensAreRetained()=runBlocking {
        val r=AccountRepository(Disk());r.load()
        r.save(BiliAccount(1,appCredentials=listOf(AppCredential("android_hd","one"))))
        r.save(BiliAccount(1,appCredentials=listOf(AppCredential("android_hd","two"))))
        assertEquals(setOf("one","two"),r.state.value.accounts.single().appCredentials.map {it.accessToken}.toSet())
        r.save(BiliAccount(1,appCredentials=listOf(AppCredential("android_hd","two"))))
        assertEquals(2,r.state.value.accounts.single().appCredentials.size)
    }
    @Test fun webSessionsCanBeSelectedWithoutChangingActiveAccount()=runBlocking {
        val r=AccountRepository(Disk());r.load();r.save(BiliAccount(2))
        r.save(BiliAccount(1,cookies=listOf(CookieRecord("SESSDATA","old"))))
        r.save(BiliAccount(1,cookies=listOf(CookieRecord("SESSDATA","new"))))
        val a=r.state.value.accounts.single {it.mid==1L}
        r.useWebSession(1,a.revision,0)
        assertEquals(2L,r.state.value.activeMid)
        val b=r.state.value.accounts.single {it.mid==1L}
        assertEquals("old",b.cookies.single().value)
        assertEquals("new",b.webSessions.single().cookies.single().value)
    }
}

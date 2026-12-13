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
    @Test fun repeatedTokenKeepsIdentityAliasAndDefault()=runBlocking {
        val r=AccountRepository(Disk());r.load()
        val original=AppCredential("android_hd","same","refresh",credentialId="stable",alias="平板")
        r.save(BiliAccount(1,appCredentials=listOf(original),defaultAppCredentialId="stable"))
        r.save(BiliAccount(1,appCredentials=listOf(AppCredential("android_hd","same"))))
        val a=r.state.value.accounts.single();val token=a.appCredentials.single()
        assertEquals("stable",token.credentialId);assertEquals("平板",token.alias)
        assertEquals("refresh",token.refreshToken);assertEquals("stable",a.defaultAppCredentialId)
    }
    @Test fun equalCookiesDifferentRefreshMaterialsRemainInHistory()=runBlocking {
        val r=AccountRepository(Disk());r.load()
        val cookies=listOf(CookieRecord("SESSDATA","same"))
        r.save(BiliAccount(1,cookies=cookies,webRefreshToken="first"))
        r.save(BiliAccount(1,cookies=cookies,webRefreshToken="second"))
        r.save(BiliAccount(1,cookies=cookies,webRefreshToken="third"))
        val a=r.state.value.accounts.single()
        assertEquals("third",a.webRefreshToken)
        assertEquals(setOf("first","second"),a.webSessions.map {it.refreshToken}.toSet())
    }
    @Test fun differentCookieSessionDoesNotBorrowOldRefreshToken()=runBlocking {
        val r=AccountRepository(Disk());r.load()
        r.save(BiliAccount(1,cookies=listOf(CookieRecord("SESSDATA","old")),webRefreshToken="old-refresh"))
        r.save(BiliAccount(1,cookies=listOf(CookieRecord("SESSDATA","new"))))
        val a=r.state.value.accounts.single()
        assertEquals("",a.webRefreshToken);assertEquals("old-refresh",a.webSessions.single().refreshToken)
    }
    @Test fun backupMergeKeepsLocalTokenIdentityAndWebSession() {
        val cookies=listOf(CookieRecord("SESSDATA","existing"))
        val local=BiliAccount(1,cookies=cookies,webRefreshToken="web-refresh",appCredentials=listOf(AppCredential("tv","same",credentialId="stable",alias="电视")),defaultAppCredentialId="stable")
        val backup=AccountBackup(accounts=listOf(BiliAccount(1,appCredentials=listOf(AppCredential("tv","same")))))
        val merged=BackupCodec.merge(AccountState(accounts=listOf(local)),backup,ImportConflict.KEEP_METADATA,false).accounts.single()
        assertEquals(cookies,merged.cookies);assertEquals("web-refresh",merged.webRefreshToken)
        assertEquals("stable",merged.appCredentials.single().credentialId)
        assertEquals("电视",merged.appCredentials.single().alias)
        assertEquals("stable",merged.defaultAppCredentialId)
    }
}

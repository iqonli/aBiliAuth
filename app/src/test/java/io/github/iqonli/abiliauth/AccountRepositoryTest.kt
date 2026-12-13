// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth

import io.github.iqonli.abiliauth.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AccountRepositoryTest {
    private class Disk(var value: AccountState=AccountState()): AccountPersistence {
        var fail=false
        override fun read()=value
        override fun write(state: AccountState) { if(fail) error("disk");value=state }
    }
    @Test fun addingDoesNotActivateAndReloadKeepsState()=runBlocking {
        val disk=Disk();val repo=AccountRepository(disk);repo.load()
        repo.save(BiliAccount(1));repo.save(BiliAccount(2))
        assertEquals(1L,repo.state.value.activeMid)
        val reloaded=AccountRepository(disk);reloaded.load();assertEquals(repo.state.value,reloaded.state.value)
    }
    @Test fun duplicateUidPreservesMetadataAndOtherPlatforms()=runBlocking {
        val repo=AccountRepository(Disk());repo.load()
        repo.save(BiliAccount(1,alias="我的账号",note="说明",createdAt=10,appCredentials=listOf(AppCredential("tv","old"))))
        repo.save(BiliAccount(1,appCredentials=listOf(AppCredential("android_hd","new"))))
        val a=repo.state.value.accounts.single();assertEquals("我的账号",a.alias);assertEquals(10L,a.createdAt);assertEquals(2,a.appCredentials.size)
    }
    @Test fun activationAndRemovalFallBack()=runBlocking {
        val repo=AccountRepository(Disk());repo.load();repo.save(BiliAccount(1));repo.save(BiliAccount(2));repo.activate(2)
        assertEquals(2L,repo.state.value.activeMid);repo.remove(2);assertEquals(1L,repo.state.value.activeMid)
        repo.remove(1);assertNull(repo.state.value.activeMid)
    }
    @Test fun deletingClearsPurposeBinding()=runBlocking {
        val repo=AccountRepository(Disk(AccountState(accounts=listOf(BiliAccount(1),BiliAccount(2)),activeMid=1,purposes=mapOf("PLAYBACK" to 2L))))
        repo.load();repo.remove(2);assertTrue(repo.state.value.purposes.isEmpty())
    }
    @Test fun failedWriteDoesNotChangeMemory()=runBlocking {
        val disk=Disk();val repo=AccountRepository(disk);repo.load();repo.save(BiliAccount(1));disk.fail=true
        assertTrue(runCatching { repo.save(BiliAccount(2)) }.isFailure);assertEquals(listOf(1L),repo.state.value.accounts.map { it.mid })
    }
    @Test fun staleResponseCannotRecreateDeletedAccount()=runBlocking {
        val repo=AccountRepository(Disk());repo.load();repo.save(BiliAccount(1));val rev=repo.state.value.accounts.single().revision
        repo.remove(1);repo.updateCookies(1,rev,listOf(CookieRecord("SESSDATA","x")));assertTrue(repo.state.value.accounts.isEmpty())
    }
    @Test fun reauthenticationRejectsOldResponse()=runBlocking {
        val repo=AccountRepository(Disk());repo.load();repo.save(BiliAccount(1));val rev=repo.state.value.accounts.single().revision
        repo.save(BiliAccount(1,cookies=listOf(CookieRecord("SESSDATA","new"))))
        repo.updateCookies(1,rev,listOf(CookieRecord("SESSDATA","old")))
        assertEquals("new",repo.state.value.accounts.single().cookies.single().value)
    }
    @Test fun parallelAddsDoNotLoseAccounts()=runBlocking {
        val repo=AccountRepository(Disk());repo.load()
        coroutineScope { (1L..50L).map { mid -> launch(Dispatchers.Default) { repo.save(BiliAccount(mid)) } }.joinAll() }
        assertEquals(50,repo.state.value.accounts.size)
    }
    @Test fun unreadableDiskDoesNotBecomeEmptyStore()=runBlocking {
        val disk=object:AccountPersistence { override fun read(): AccountState=throw StorageException();override fun write(state: AccountState)=error("must not write") }
        val repo=AccountRepository(disk);assertTrue(runCatching {repo.load()}.isFailure)
        assertTrue(runCatching {repo.save(BiliAccount(1))}.isFailure)
    }
    @Test fun credentialsDoNotLeakThroughToString() {
        val a=BiliAccount(1,cookies=listOf(CookieRecord("SESSDATA","secret")),appCredentials=listOf(AppCredential("tv","secret")))
        assertFalse(a.toString().contains("secret"));assertFalse(a.cookies.toString().contains("secret"));assertFalse(a.appCredentials.toString().contains("secret"))
    }
}

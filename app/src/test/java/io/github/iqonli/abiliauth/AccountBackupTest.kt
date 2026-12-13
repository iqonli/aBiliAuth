// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth

import io.github.iqonli.abiliauth.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AccountBackupTest {
    private class Disk(var value: AccountState=AccountState()): AccountPersistence {
        var fail=false
        override fun read()=value
        override fun write(state: AccountState) {check(!fail);value=state}
    }
    @Test fun roundTripRetainsCookiesPlatformsAndMetadata() {
        val account=BiliAccount(12,name="name",alias="alias",note="note",sortOrder=7,
            cookies=listOf(CookieRecord("DedeUserID","12"),CookieRecord("extra","a=b",domain="passport.bilibili.com",path="/x")),
            appCredentials=listOf(AppCredential("tv","t"),AppCredential("android_hd","h")))
        val backup=BackupCodec.decode(BackupCodec.encode(AccountState(accounts=listOf(account),activeMid=12,purposes=mapOf("PLAYBACK" to 12L))))
        assertEquals(account,backup.accounts.single());assertEquals(12L,backup.activeMid)
        assertEquals(12L,backup.purposes["PLAYBACK"])
    }
    @Test fun duplicateUidInBackupIsRejected() {
        val wire=BackupCodec.json.encodeToString(AccountBackup.serializer(),AccountBackup(accounts=listOf(BiliAccount(1),BiliAccount(1))))
        assertTrue(runCatching {BackupCodec.decode(wire)}.isFailure)
    }
    @Test fun mismatchedCookieUidIsRejected() {
        val wire=BackupCodec.encode(AccountState(accounts=listOf(BiliAccount(1,cookies=listOf(CookieRecord("DedeUserID","2"))))))
        assertTrue(runCatching {BackupCodec.decode(wire)}.isFailure)
    }
    @Test fun conflictModesPreserveOrReplaceLocalMetadata() {
        val local=AccountState(accounts=listOf(BiliAccount(1,alias="local",note="keep")),activeMid=1)
        val backup=AccountBackup(accounts=listOf(BiliAccount(1,alias="imported",cookies=listOf(CookieRecord("SESSDATA","new")))))
        assertEquals("local",BackupCodec.merge(local,backup,ImportConflict.KEEP_METADATA,false).accounts.single().alias)
        assertEquals("imported",BackupCodec.merge(local,backup,ImportConflict.OVERWRITE,false).accounts.single().alias)
        assertEquals(local,BackupCodec.merge(local,backup,ImportConflict.SKIP,false))
    }
    @Test fun restoreKeepsCurrentAccountUnlessRequested() {
        val local=AccountState(accounts=listOf(BiliAccount(1)),activeMid=1)
        val backup=AccountBackup(accounts=listOf(BiliAccount(2)),activeMid=2,purposes=mapOf("PLAYBACK" to 2L))
        assertEquals(1L,BackupCodec.merge(local,backup,ImportConflict.OVERWRITE,false).activeMid)
        assertEquals(2L,BackupCodec.merge(local,backup,ImportConflict.OVERWRITE,true).activeMid)
    }
    @Test fun failedRestoreDoesNotPartiallyWriteAccounts()=runBlocking {
        val disk=Disk(AccountState(accounts=listOf(BiliAccount(1)),activeMid=1))
        val repo=AccountRepository(disk);repo.load();disk.fail=true
        assertTrue(runCatching {repo.restore(AccountBackup(accounts=listOf(BiliAccount(2),BiliAccount(3))),ImportConflict.OVERWRITE,false)}.isFailure)
        assertEquals(listOf(1L),repo.state.value.accounts.map {it.mid})
        assertEquals(listOf(1L),disk.value.accounts.map {it.mid})
    }
    @Test fun staleEditorCannotOverwriteNewCredentials()=runBlocking {
        val repo=AccountRepository(Disk());repo.load();repo.save(BiliAccount(1))
        val revision=repo.state.value.accounts.single().revision
        repo.editCredentials(1,revision,cookies=listOf(CookieRecord("SESSDATA","new")))
        assertTrue(runCatching {repo.editCredentials(1,revision,cookies=emptyList())}.isFailure)
        assertEquals("new",repo.state.value.accounts.single().cookies.single().value)
    }
    @Test fun sortingAndBulkRemovalPersist()=runBlocking {
        val repo=AccountRepository(Disk());repo.load();repo.save(BiliAccount(1));repo.save(BiliAccount(2));repo.move(2,-1)
        assertEquals(listOf(2L,1L),repo.state.value.accounts.map {it.mid})
        repo.setPurpose("PLAYBACK",2);repo.removeMany(setOf(1,2));assertTrue(repo.state.value.accounts.isEmpty());assertTrue(repo.state.value.purposes.isEmpty());assertNull(repo.state.value.activeMid)
    }
    @Test fun publicExportHasNoCredentials() {
        val text=BackupCodec.json.encodeToString(PublicAccount.serializer(),PublicAccount(1,"name","alias","face","note"))
        assertFalse(text.contains("cookies"));assertFalse(text.contains("accessToken"));assertFalse(text.contains("refreshToken"))
    }

    @Test fun restoringLegacyBackupMigratesWebSessionAliasesByCreationTime()=runBlocking {
        val legacy=AccountBackup(accounts=listOf(BiliAccount(10,
            cookies=listOf(CookieRecord("SESSDATA","current")),
            webSessions=listOf(
                WebSession(listOf(CookieRecord("SESSDATA","later")),capturedAt=30),
                WebSession(listOf(CookieRecord("SESSDATA","earlier")),capturedAt=10)
            )
        )))
        val repo=AccountRepository(Disk());repo.load()
        repo.restore(legacy,ImportConflict.OVERWRITE,false)

        val restored=repo.state.value.accounts.single()
        assertEquals(listOf("会话2","会话1"),restored.webSessions.map {it.alias})
        assertEquals("会话3",restored.webSessionAlias)
    }

    @Test fun allCredentialsRestoreIntoFreshInstallation()=runBlocking {
        // Model a repository-persisted account: active and archived WEB sessions
        // already have stable names. Blank names are reserved for legacy migration.
        val original=BiliAccount(10,cookies=listOf(CookieRecord("SESSDATA","current")),
            appCredentials=listOf(AppCredential("tv","one","r1"),AppCredential("tv","two","r2")),
            webSessions=listOf(WebSession(listOf(CookieRecord("SESSDATA","previous")),"web-refresh","WEB",capturedAt=100,alias="会话1")),
            webRefreshToken="current-refresh",webSessionAlias="会话2",webCapturedAt=200)
        val backup=BackupCodec.decode(BackupCodec.encode(AccountState(accounts=listOf(original),activeMid=10)))
        val repo=AccountRepository(Disk());repo.load();repo.restore(backup,ImportConflict.OVERWRITE,true)
        val restored=repo.state.value.accounts.single()
        assertEquals(original.cookies,restored.cookies)
        assertEquals(original.webSessions,restored.webSessions)
        assertEquals(original.webRefreshToken,restored.webRefreshToken)
        assertEquals(original.webSessionAlias,restored.webSessionAlias)
        assertEquals(original.webCapturedAt,restored.webCapturedAt)
        assertEquals(listOf("one","two"),restored.appCredentials.map {it.accessToken})
        assertEquals(listOf("r1","r2"),restored.appCredentials.map {it.refreshToken})
        assertEquals(10L,repo.state.value.activeMid)
    }
}

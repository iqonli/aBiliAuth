// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

interface AccountPersistence { fun read(): AccountState; fun write(state: AccountState) }

/** One transaction stores account metadata and credentials together. Cache changes only after disk success. */
class AccountRepository(private val disk: AccountPersistence) {
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(AccountState())
    val state = mutable.asStateFlow()
    private var loaded = false
    suspend fun load() = mutex.withLock {
        if (!loaded) { mutable.value = disk.read(); loaded = true }
    }
    private fun commit(next: AccountState) { check(loaded); disk.write(next); mutable.value = next }
    suspend fun save(account: BiliAccount, activate: Boolean = false) = mutex.withLock {
        check(loaded)
        require(account.mid > 0) { "UID 无效" }
        val before = mutable.value
        val old = before.accounts.find { it.mid == account.mid }
        val merged = if (old == null) account.copy(sortOrder = before.accounts.size.toLong()) else account.copy(
            alias = old.alias, note = old.note, createdAt = old.createdAt, sortOrder = old.sortOrder,
            name = account.name.ifBlank { old.name }, face = account.face.ifBlank { old.face },
            lastUsedAt = old.lastUsedAt,
            defaultAppCredentialId=old.defaultAppCredentialId,
            webSessions = if(account.cookies.isNotEmpty() && old.cookies.isNotEmpty() && (old.cookies!=account.cookies || (account.webRefreshToken.isNotBlank() && old.webRefreshToken!=account.webRefreshToken)))
                (old.webSessions+WebSession(old.cookies,old.webRefreshToken,old.source)).distinctBy {it.cookies to it.refreshToken} else old.webSessions,
            cookies = if (account.cookies.isEmpty()) old.cookies else account.cookies,
            webRefreshToken = if(account.cookies.isEmpty() || account.cookies==old.cookies) account.webRefreshToken.ifBlank {old.webRefreshToken} else account.webRefreshToken,
            webState = if (account.cookies.isEmpty()) old.webState else account.webState,
            appCredentials = (old.appCredentials.filter { a -> account.appCredentials.none { it.platform == a.platform && it.accessToken == a.accessToken } } + account.appCredentials.map {incoming ->
                val existing=old.appCredentials.find {it.platform==incoming.platform && it.accessToken==incoming.accessToken}
                if(existing==null) incoming else incoming.copy(credentialId=existing.credentialId,alias=existing.alias,
                    refreshToken=incoming.refreshToken.ifBlank {existing.refreshToken},buvid=incoming.buvid.ifBlank {existing.buvid},deviceId=incoming.deviceId.ifBlank {existing.deviceId})
            }),
            revision = UUID.randomUUID().toString()
        )
        val items = before.accounts.filterNot { it.mid == merged.mid } + merged
        commit(before.copy(accounts = items.sortedBy { it.sortOrder }, activeMid =
            if (activate || before.activeMid == null) merged.mid else before.activeMid))
    }
    suspend fun activate(mid: Long) = mutex.withLock {
        val s = mutable.value
        require(s.accounts.any { it.mid == mid }) { "账号不存在" }
        commit(s.copy(activeMid = mid, accounts = s.accounts.map { if (it.mid == mid) it.copy(lastUsedAt = System.currentTimeMillis()) else it }))
    }
    suspend fun remove(mid: Long) = mutex.withLock {
        val s = mutable.value; val rest = s.accounts.filterNot { it.mid == mid }
        commit(s.copy(accounts = rest, activeMid = if (s.activeMid == mid) rest.firstOrNull()?.mid else s.activeMid,
            purposes = s.purposes.filterValues { it != mid }))
    }
    suspend fun rename(mid: Long, alias: String, note: String) = mutex.withLock {
        val s = mutable.value
        require(s.accounts.any { it.mid == mid }) { "账号不存在" }
        commit(s.copy(accounts = s.accounts.map { if (it.mid == mid) it.copy(alias=alias.trim(),note=note.trim()) else it }))
    }
    suspend fun updateCookies(mid: Long, revision: String, cookies: List<CookieRecord>) = mutex.withLock {
        val s = mutable.value; val account = s.accounts.find { it.mid == mid && it.revision == revision } ?: return@withLock
        commit(s.copy(accounts = s.accounts.map { if (it.mid == mid) account.copy(cookies = cookies) else it }))
    }
    suspend fun editCredentials(mid: Long, revision: String, cookies: List<CookieRecord>?=null, apps: List<AppCredential>?=null) = mutex.withLock {
        val before=mutable.value
        val a=before.accounts.singleOrNull {it.mid==mid} ?: error("账号不存在")
        check(a.revision==revision) {"凭据已更新，请重新打开"}
        val next=a.copy(webSessions=if(cookies!=null && cookies!=a.cookies && a.cookies.isNotEmpty())
            (a.webSessions+WebSession(a.cookies,a.webRefreshToken,a.source)).distinctBy {it.cookies to it.refreshToken} else a.webSessions,cookies=cookies ?: a.cookies,appCredentials=apps ?: a.appCredentials,
            webState=if(cookies==null) a.webState else if(cookies.isEmpty()) "未添加" else "未验证",
            webRefreshToken=if(cookies==null || cookies==a.cookies) a.webRefreshToken else "",
            revision=UUID.randomUUID().toString())
        // Use the backup validator for edited records as well as imported files.
        BackupCodec.decode(BackupCodec.json.encodeToString(AccountBackup.serializer(),AccountBackup(accounts=listOf(next))))
        commit(before.copy(accounts=before.accounts.map {if(it.mid==mid) next else it}))
    }
    suspend fun restore(backup: AccountBackup,conflict: ImportConflict,restoreBindings: Boolean) = mutex.withLock {
        val validated=BackupCodec.decode(BackupCodec.json.encodeToString(AccountBackup.serializer(),backup))
        commit(BackupCodec.merge(mutable.value,validated,conflict,restoreBindings))
    }
    suspend fun move(mid: Long,delta: Int) = mutex.withLock {
        val s=mutable.value;val list=s.accounts.toMutableList();val index=list.indexOfFirst {it.mid==mid}
        require(index>=0) {"账号不存在"}
        val target=(index+delta).coerceIn(0,list.lastIndex)
        java.util.Collections.swap(list,index,target)
        commit(s.copy(accounts=list.mapIndexed {i,a -> a.copy(sortOrder=i.toLong())}))
    }
    suspend fun removeMany(mids: Set<Long>) = mutex.withLock {
        val s=mutable.value;val rest=s.accounts.filterNot {it.mid in mids}
        commit(s.copy(accounts=rest,activeMid=s.activeMid?.takeUnless {it in mids} ?: rest.firstOrNull()?.mid,
            purposes=s.purposes.filterValues {it !in mids}))
    }
    suspend fun setPurpose(purpose: String,mid: Long?) = mutex.withLock {
        require(purpose in setOf("RECOMMENDATION","WATCH_HISTORY","PLAYBACK")) {"用途无效"}
        val s=mutable.value
        require(mid==null || s.accounts.any {it.mid==mid}) {"账号不存在"}
        commit(s.copy(purposes=if(mid==null) s.purposes-purpose else s.purposes+(purpose to mid)))
    }
    suspend fun markWebState(mid: Long,revision: String,status: String) = mutex.withLock {
        val s=mutable.value
        if(s.accounts.none {it.mid==mid && it.revision==revision}) return@withLock
        commit(s.copy(accounts=s.accounts.map {if(it.mid==mid) it.copy(webState=status) else it}))
    }
    suspend fun markAppState(mid: Long,revision: String,credentialId: String,status: String) = mutex.withLock {
        val s=mutable.value
        if(s.accounts.none {it.mid==mid && it.revision==revision}) return@withLock
        commit(s.copy(accounts=s.accounts.map {if(it.mid==mid) it.copy(appCredentials=it.appCredentials.map {c ->if(c.credentialId==credentialId) c.copy(state=status) else c}) else it}))
    }
    suspend fun useWebSession(mid: Long,revision: String,index: Int) = mutex.withLock {
        val s=mutable.value;val a=s.accounts.single {it.mid==mid}
        check(a.revision==revision) {"凭据已变化"}
        val selected=a.webSessions[index]
        val archived=(a.webSessions.filterIndexed {i,_ ->i!=index}+WebSession(a.cookies,a.webRefreshToken,a.source)).distinctBy {it.cookies to it.refreshToken}
        val updated=a.copy(cookies=selected.cookies,webRefreshToken=selected.refreshToken,source=selected.source,
            webSessions=archived,webState="未验证",revision=UUID.randomUUID().toString())
        commit(s.copy(accounts=s.accounts.map {if(it.mid==mid) updated else it}))
    }
    suspend fun credentialMetadata(mid: Long,id: String,alias: String?=null,setDefault: Boolean=false) = mutex.withLock {
        val state=mutable.value;val account=state.accounts.single {it.mid==mid}
        require(account.appCredentials.any {it.credentialId==id}) {"凭据不存在"}
        val next=account.copy(defaultAppCredentialId=if(setDefault) id else account.defaultAppCredentialId,
            appCredentials=account.appCredentials.map {if(it.credentialId==id && alias!=null) it.copy(alias=alias.trim()) else it})
        commit(state.copy(accounts=state.accounts.map {if(it.mid==mid) next else it}))
    }
}

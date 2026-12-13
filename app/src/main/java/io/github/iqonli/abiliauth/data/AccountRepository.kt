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
        if (!loaded) {
            val stored = disk.read()
            val normalized = stored.copy(accounts = stored.accounts.map(::normalizeWebSessionMetadata))
            if (normalized != stored) disk.write(normalized)
            mutable.value = normalized
            loaded = true
        }
    }
    private fun commit(next: AccountState) { check(loaded); disk.write(next); mutable.value = next }
    suspend fun save(account: BiliAccount, activate: Boolean = false, expectedRevision: String? = null) = mutex.withLock {
        check(loaded)
        require(account.mid > 0) { "UID 无效" }
        val before = mutable.value
        val old = before.accounts.find { it.mid == account.mid }
        if (expectedRevision != null && old?.revision != expectedRevision) {
            throw IllegalStateException("账号凭据已变化，请重新尝试")
        }
        val merged = if (old == null) {
            normalizeWebSessionMetadata(account.copy(
                sortOrder = before.accounts.size.toLong(),
                webCapturedAt = account.webCapturedAt.takeIf { it > 0L }
                    ?: if (account.cookies.isNotEmpty()) System.currentTimeMillis() else 0L
            ))
        } else {
            val incomingWebChanged = account.cookies.isNotEmpty() &&
                (old.cookies != account.cookies ||
                    (account.webRefreshToken.isNotBlank() && old.webRefreshToken != account.webRefreshToken))
            val archivedCurrent = if (incomingWebChanged && old.cookies.isNotEmpty()) {
                WebSession(
                    old.cookies, old.webRefreshToken, old.source,
                    capturedAt = old.webCapturedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    alias = old.webSessionAlias.ifBlank { nextWebSessionAlias(old.webSessions) }
                )
            } else null
            val history = (old.webSessions + listOfNotNull(archivedCurrent))
                .distinctBy { it.cookies to it.refreshToken }
            val currentCookies = if (account.cookies.isEmpty()) old.cookies else account.cookies
            val currentAlias = when {
                currentCookies.isEmpty() -> ""
                incomingWebChanged -> account.webSessionAlias
                old.webSessionAlias.isNotBlank() -> old.webSessionAlias
                else -> nextWebSessionAlias(history)
            }
            val currentCapturedAt = when {
                currentCookies.isEmpty() -> 0L
                incomingWebChanged -> account.webCapturedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                old.webCapturedAt > 0L -> old.webCapturedAt
                else -> System.currentTimeMillis()
            }
            normalizeWebSessionMetadata(account.copy(
                alias = old.alias, note = old.note, createdAt = old.createdAt, sortOrder = old.sortOrder,
                name = account.name.ifBlank { old.name }, face = account.face.ifBlank { old.face },
                lastUsedAt = old.lastUsedAt,
                source = when {
                    incomingWebChanged -> account.source
                    old.cookies.isNotEmpty() -> old.source
                    else -> account.source.ifBlank { old.source }
                },
                defaultAppCredentialId = old.defaultAppCredentialId,
                webSessions = history,
                cookies = currentCookies,
                webRefreshToken = if (account.cookies.isEmpty() || account.cookies == old.cookies)
                    account.webRefreshToken.ifBlank { old.webRefreshToken } else account.webRefreshToken,
                webState = if (account.cookies.isEmpty()) old.webState else account.webState,
                webSessionAlias = currentAlias,
                webCapturedAt = currentCapturedAt,
                appCredentials = (old.appCredentials.filter { a ->
                    account.appCredentials.none { it.platform == a.platform && it.accessToken == a.accessToken }
                } + account.appCredentials.map { incoming ->
                    val existing = old.appCredentials.find {
                        it.platform == incoming.platform && it.accessToken == incoming.accessToken
                    }
                    if (existing == null) incoming else incoming.copy(
                        credentialId = existing.credentialId, alias = existing.alias,
                        refreshToken = incoming.refreshToken.ifBlank { existing.refreshToken },
                        buvid = incoming.buvid.ifBlank { existing.buvid },
                        deviceId = incoming.deviceId.ifBlank { existing.deviceId }
                    )
                }),
                revision = UUID.randomUUID().toString()
            ))
        }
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
        val s = mutable.value
        val account = s.accounts.find { it.mid == mid && it.revision == revision } ?: return@withLock
        val changed = cookies != account.cookies
        val history = if (changed && account.cookies.isNotEmpty()) {
            (account.webSessions + WebSession(
                account.cookies, account.webRefreshToken, account.source,
                capturedAt = account.webCapturedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                alias = account.webSessionAlias.ifBlank { nextWebSessionAlias(account.webSessions) }
            )).distinctBy { it.cookies to it.refreshToken }
        } else account.webSessions
        val updated = normalizeWebSessionMetadata(account.copy(
            cookies = cookies,
            webSessions = history,
            webSessionAlias = when {
                cookies.isEmpty() -> ""
                changed -> nextWebSessionAlias(history)
                else -> account.webSessionAlias
            },
            webCapturedAt = when {
                cookies.isEmpty() -> 0L
                changed -> System.currentTimeMillis()
                else -> account.webCapturedAt
            },
            webState = if (cookies.isEmpty()) "未添加" else "未验证"
        ))
        commit(s.copy(accounts = s.accounts.map { if (it.mid == mid) updated else it }))
    }
    suspend fun editCredentials(mid: Long, revision: String, cookies: List<CookieRecord>?=null, apps: List<AppCredential>?=null) = mutex.withLock {
        val before = mutable.value
        val a = before.accounts.singleOrNull { it.mid == mid } ?: error("账号不存在")
        check(a.revision == revision) { "凭据已更新，请重新打开" }
        val webChanged = cookies != null && cookies != a.cookies
        val history = if (webChanged && a.cookies.isNotEmpty()) {
            (a.webSessions + WebSession(
                a.cookies, a.webRefreshToken, a.source,
                capturedAt = a.webCapturedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                alias = a.webSessionAlias.ifBlank { nextWebSessionAlias(a.webSessions) }
            )).distinctBy { it.cookies to it.refreshToken }
        } else a.webSessions
        val nextCookies = cookies ?: a.cookies
        val next = a.copy(
            webSessions = history,
            cookies = nextCookies,
            webSessionAlias = when {
                nextCookies.isEmpty() -> ""
                webChanged -> nextWebSessionAlias(history)
                else -> a.webSessionAlias
            },
            webCapturedAt = when {
                nextCookies.isEmpty() -> 0L
                webChanged -> System.currentTimeMillis()
                else -> a.webCapturedAt
            },
            appCredentials = apps ?: a.appCredentials,
            webState = if (cookies == null) a.webState else if (cookies.isEmpty()) "未添加" else "未验证",
            webRefreshToken = if (cookies == null || cookies == a.cookies) a.webRefreshToken else "",
            revision = UUID.randomUUID().toString()
        )
        BackupCodec.decode(BackupCodec.json.encodeToString(AccountBackup.serializer(), AccountBackup(accounts=listOf(next))))
        commit(before.copy(accounts=before.accounts.map { if (it.mid == mid) next else it }))
    }
    suspend fun restore(backup: AccountBackup,conflict: ImportConflict,restoreBindings: Boolean) = mutex.withLock {
        val validated = BackupCodec.decode(BackupCodec.json.encodeToString(AccountBackup.serializer(), backup))
        val merged = BackupCodec.merge(mutable.value, validated, conflict, restoreBindings)
        commit(merged.copy(accounts = merged.accounts.map(::normalizeWebSessionMetadata)))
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
    suspend fun useWebSession(mid: Long, revision: String, index: Int) = mutex.withLock {
        val s = mutable.value
        val a = s.accounts.single { it.mid == mid }
        check(a.revision == revision) { "凭据已变化" }
        val selected = a.webSessions[index]
        val currentArchive = if (a.cookies.isNotEmpty()) listOf(WebSession(
            a.cookies, a.webRefreshToken, a.source,
            capturedAt = a.webCapturedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
            alias = a.webSessionAlias.ifBlank { nextWebSessionAlias(a.webSessions) }
        )) else emptyList()
        val archived = (a.webSessions.filterIndexed { i, _ -> i != index } + currentArchive)
            .filter { it.cookies.isNotEmpty() }
            .distinctBy { it.cookies to it.refreshToken }
        val updated = a.copy(
            cookies = selected.cookies,
            webRefreshToken = selected.refreshToken,
            source = selected.source,
            webSessionAlias = selected.alias.ifBlank { nextWebSessionAlias(archived) },
            webCapturedAt = selected.capturedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
            webSessions = archived,
            webState = "未验证",
            revision = UUID.randomUUID().toString()
        )
        commit(s.copy(accounts = s.accounts.map { if (it.mid == mid) updated else it }))
    }
    suspend fun credentialMetadata(mid: Long,id: String,alias: String?=null,setDefault: Boolean=false) = mutex.withLock {
        val state=mutable.value;val account=state.accounts.single {it.mid==mid}
        require(account.appCredentials.any {it.credentialId==id}) {"凭据不存在"}
        val next=account.copy(defaultAppCredentialId=if(setDefault) id else account.defaultAppCredentialId,
            appCredentials=account.appCredentials.map {if(it.credentialId==id && alias!=null) it.copy(alias=alias.trim()) else it})
        commit(state.copy(accounts=state.accounts.map {if(it.mid==mid) next else it}))
    }
}

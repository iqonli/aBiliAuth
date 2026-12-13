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
            cookies = if (account.cookies.isEmpty()) old.cookies else account.cookies,
            webRefreshToken = account.webRefreshToken.ifBlank { old.webRefreshToken },
            webState = if (account.cookies.isEmpty()) old.webState else account.webState,
            appCredentials = (old.appCredentials.filter { a -> account.appCredentials.none { it.platform == a.platform } } + account.appCredentials),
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
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class CookieRecord(
    val name: String, val value: String,
    val domain: String = ".bilibili.com", val path: String = "/",
    val expiresAt: Long? = null, val secure: Boolean = true,
    val httpOnly: Boolean? = null, val hostOnly: Boolean = false
) { override fun toString() = "CookieRecord(name=$name, domain=$domain)" }

@Serializable
data class AppCredential(
    val platform: String, val accessToken: String, val refreshToken: String = "",
    val expiresAt: Long? = null, val updatedAt: Long = System.currentTimeMillis(),
    val buvid: String = "", val deviceId: String = "", val state: String = "未验证", val credentialId: String = UUID.randomUUID().toString(), val alias: String = ""
) { override fun toString() = "AppCredential(platform=$platform)" }

@Serializable
data class WebSession(val cookies: List<CookieRecord>,val refreshToken: String="",val source: String="",val capturedAt: Long=System.currentTimeMillis(),val alias: String="") {
    override fun toString()="WebSession(capturedAt=$capturedAt)"
}
@Serializable
data class BiliAccount(
    val mid: Long, val name: String = "", val face: String = "",
    val alias: String = "", val note: String = "", val createdAt: Long = System.currentTimeMillis(),
    val sortOrder: Long = 0, val lastUsedAt: Long = 0,
    val cookies: List<CookieRecord> = emptyList(),
    val appCredentials: List<AppCredential> = emptyList(),
    val webSessions: List<WebSession> = emptyList(), val webRefreshToken: String = "", val source: String = "",
    val defaultAppCredentialId: String? = null, val webState: String = "未验证",
    val webSessionAlias: String = "", val webCapturedAt: Long = 0L,
    val revision: String = UUID.randomUUID().toString()
) {
    val displayName get() = alias.ifBlank { name.ifBlank { "账号 $mid" } }
    override fun toString() = "BiliAccount(mid=$mid)"
}

@Serializable
data class AccountState(val version: Int = 1, val accounts: List<BiliAccount> = emptyList(),
    val activeMid: Long? = null, val purposes: Map<String, Long> = emptyMap()) {
    override fun toString() = "AccountState(count=${accounts.size}, activeMid=$activeMid)"
}

data class LoginCandidate(val cookies: List<CookieRecord>, val apps: List<AppCredential> = emptyList(),
    val mid: Long? = null, val name: String = "", val face: String = "",
    val webRefreshToken: String = "", val source: String = "") {
    override fun toString() = "LoginCandidate(mid=$mid, source=$source)"
}


/** Stable names are assigned once and persisted with each WEB session. */
internal fun nextWebSessionAlias(sessions: List<WebSession>, currentAlias: String = ""): String {
    val pattern = Regex("^会话\\s*(\\d+)$")
    val maxNumber = (sessions.map { it.alias } + currentAlias)
        .mapNotNull { pattern.matchEntire(it.trim())?.groupValues?.get(1)?.toIntOrNull() }
        .maxOrNull() ?: 0
    return "会话${maxNumber + 1}"
}

/** One-time migration for older backups that did not persist session names. */
internal fun normalizeWebSessionMetadata(account: BiliAccount): BiliAccount {
    val existingAliases = account.webSessions.map { it.alias } + account.webSessionAlias
    val pattern = Regex("^会话\\s*(\\d+)$")
    var next = existingAliases.mapNotNull {
        pattern.matchEntire(it.trim())?.groupValues?.get(1)?.toIntOrNull()
    }.maxOrNull()?.plus(1) ?: 1

    val indexed = account.webSessions.withIndex()
    val missingHistory = indexed.filter { it.value.alias.isBlank() }
        .sortedWith(compareBy<IndexedValue<WebSession>> { it.value.capturedAt }.thenBy { it.index })
        .associate { it.index to "会话${next++}" }

    val normalizedHistory = account.webSessions.mapIndexed { index, session ->
        if (session.alias.isNotBlank()) session else session.copy(alias = missingHistory[index] ?: session.alias)
    }

    val currentHasCookies = account.cookies.isNotEmpty()
    val currentAlias = if (!currentHasCookies) "" else account.webSessionAlias.ifBlank {
        "会话${next++}"
    }
    val currentCapturedAt = if (!currentHasCookies) 0L else account.webCapturedAt.takeIf { it > 0L } ?: account.createdAt

    return account.copy(
        webSessions = normalizedHistory,
        webSessionAlias = currentAlias,
        webCapturedAt = currentCapturedAt
    )
}

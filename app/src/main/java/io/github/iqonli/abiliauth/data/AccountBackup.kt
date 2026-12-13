// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class AccountBackup(val format: String="abiliauth-account-backup",val version: Int=1,
    val exportedAt: Long=System.currentTimeMillis(),val accounts: List<BiliAccount>,
    val activeMid: Long?=null,val purposes: Map<String,Long> = emptyMap()) {
    override fun toString()="AccountBackup(count=${accounts.size})"
}
@Serializable
data class PublicAccount(val mid: Long,val name: String,val alias: String,val face: String,val note: String)
enum class ImportConflict { KEEP_METADATA, OVERWRITE, SKIP }
object BackupCodec {
    val json=Json {ignoreUnknownKeys=true;encodeDefaults=true;prettyPrint=true}
    fun encode(state: AccountState,mid: Long?=null): String {
        val accounts=if(mid==null) state.accounts else listOf(state.accounts.single {it.mid==mid})
        val ids=accounts.map {it.mid}.toSet()
        return json.encodeToString(AccountBackup.serializer(),AccountBackup(accounts=accounts,
            activeMid=state.activeMid?.takeIf {it in ids},purposes=state.purposes.filterValues {it in ids}))
    }
    fun decode(text: String): AccountBackup {
        require(text.length<=8_000_000) {"备份过大"}
        val backup=json.decodeFromString<AccountBackup>(text)
        require(backup.format=="abiliauth-account-backup" && backup.version==1) {"备份格式不支持"}
        require(backup.accounts.size in 1..1000) {"账号数量无效"}
        val ids=backup.accounts.map {it.mid}.toSet()
        require(ids.size==backup.accounts.size && ids.all {it>0}) {"备份 UID 无效"}
        require(backup.activeMid==null || backup.activeMid in ids) {"当前账号不存在"}
        require(backup.purposes.values.all {it in ids}) {"用途账号不存在"}
        backup.accounts.forEach {a ->
            require(a.appCredentials.map {it.platform to it.accessToken}.distinct().size==a.appCredentials.size) {"凭据重复"}
            require(a.cookies.all {it.name.isNotBlank() && !it.name.contains(';') && !it.name.contains('=') && !it.value.contains('\n') && !it.value.contains('\r')}) {"Cookie 格式错误"}
            require((a.cookies+a.webSessions.flatMap {it.cookies}).filter {it.name=="DedeUserID"}.all {it.value.toLongOrNull()==a.mid}) {"Cookie UID 不一致"}
        }
        return backup
    }
    fun merge(state: AccountState,backup: AccountBackup,conflict: ImportConflict,restoreBindings: Boolean): AccountState {
        val result=state.accounts.associateBy {it.mid}.toMutableMap()
        backup.accounts.forEach {incoming ->
            val old=result[incoming.mid]
            if(old!=null && conflict==ImportConflict.SKIP) return@forEach
            var a=incoming.copy(revision=UUID.randomUUID().toString(),webState=if(incoming.cookies.isEmpty()) "未添加" else "未验证",appCredentials=incoming.appCredentials.map {it.copy(state="未验证")})
            if (old != null && conflict == ImportConflict.KEEP_METADATA) {
                val incomingWebChanged = incoming.cookies.isNotEmpty() &&
                    (incoming.cookies != old.cookies ||
                        (incoming.webRefreshToken.isNotBlank() && incoming.webRefreshToken != old.webRefreshToken))
                val archivedCurrent = if (incomingWebChanged && old.cookies.isNotEmpty()) listOf(WebSession(
                    old.cookies, old.webRefreshToken, old.source,
                    capturedAt = old.webCapturedAt.takeIf { it > 0L } ?: old.createdAt,
                    alias = old.webSessionAlias.ifBlank { nextWebSessionAlias(old.webSessions) }
                )) else emptyList()
                val history = (old.webSessions + a.webSessions + archivedCurrent)
                    .filter { it.cookies.isNotEmpty() }
                    .distinctBy { it.cookies to it.refreshToken }
                val mergedCookies = if (incoming.cookies.isEmpty()) old.cookies else incoming.cookies
                a = a.copy(
                    alias = old.alias, note = old.note, createdAt = old.createdAt, sortOrder = old.sortOrder,
                    defaultAppCredentialId = old.defaultAppCredentialId,
                    source = when {
                        incomingWebChanged -> incoming.source
                        old.cookies.isNotEmpty() -> old.source
                        else -> incoming.source.ifBlank { old.source }
                    },
                    cookies = mergedCookies,
                    webRefreshToken = when {
                        incoming.cookies.isEmpty() -> old.webRefreshToken
                        incomingWebChanged -> incoming.webRefreshToken
                        else -> old.webRefreshToken
                    },
                    webState = if (mergedCookies.isEmpty()) "未添加" else "未验证",
                    webSessionAlias = when {
                        mergedCookies.isEmpty() -> ""
                        incomingWebChanged -> incoming.webSessionAlias
                        else -> old.webSessionAlias
                    },
                    webCapturedAt = when {
                        mergedCookies.isEmpty() -> 0L
                        incomingWebChanged -> incoming.webCapturedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                        else -> old.webCapturedAt
                    },
                    appCredentials = old.appCredentials.filter { c ->
                        incoming.appCredentials.none { it.platform == c.platform && it.accessToken == c.accessToken }
                    } + a.appCredentials.map { c ->
                        val existing = old.appCredentials.find { it.platform == c.platform && it.accessToken == c.accessToken }
                        if (existing == null) c else c.copy(
                            credentialId = existing.credentialId, alias = existing.alias,
                            refreshToken = c.refreshToken.ifBlank { existing.refreshToken },
                            buvid = c.buvid.ifBlank { existing.buvid },
                            deviceId = c.deviceId.ifBlank { existing.deviceId }
                        )
                    },
                    webSessions = history
                )
            }
            result[a.mid] = normalizeWebSessionMetadata(a)
        }
        val accounts=result.values.sortedWith(compareBy<BiliAccount> {it.sortOrder}.thenBy {it.mid})
        return state.copy(accounts=accounts,
            activeMid=if(restoreBindings) backup.activeMid ?: state.activeMid ?: accounts.firstOrNull()?.mid else state.activeMid ?: accounts.firstOrNull()?.mid,
            purposes=if(restoreBindings) state.purposes+backup.purposes else state.purposes)
    }
}

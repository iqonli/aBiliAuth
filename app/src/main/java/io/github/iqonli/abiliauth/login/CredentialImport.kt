// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.login

import io.github.iqonli.abiliauth.data.*
import io.github.iqonli.abiliauth.network.*
import kotlinx.serialization.json.*

object CredentialImport {
    private val json=Json { ignoreUnknownKeys=true }
    fun parse(raw: String, platform: String = "android_hd"): List<LoginCandidate> {
        require(raw.length<=2_000_000) { "导入内容过大" }
        val text=raw.trim()
        if(!text.startsWith('{') && !text.startsWith('[')) return listOf(LoginCandidate(parseCookieHeader(text),source="Cookie 导入"))
        val element=json.parseToJsonElement(text)
        val list=when(element) {
            is JsonArray -> element
            is JsonObject -> (element["accounts"] as? JsonArray) ?: JsonArray(listOf(element))
            else -> throw LoginFailure("JSON 格式错误")
        }
        require(list.size in 1..100) { "账号数量无效" }
        return list.map { item ->
            val original=item as? JsonObject ?: throw LoginFailure("账号格式错误")
            val obj=original["session"] as? JsonObject ?: original
            val cookies: List<CookieRecord> = when(val c=obj["cookies"]) {
                is JsonArray -> c.map { json.decodeFromJsonElement<CookieRecord>(it) }
                is JsonObject -> c.map { CookieRecord(it.key,(it.value as? JsonPrimitive)?.content ?: throw LoginFailure("Cookie 格式错误")) }
                null -> if(obj.str("sessData").isNotBlank()) buildList<CookieRecord> {
                    add(CookieRecord("SESSDATA",obj.str("sessData")))
                    if(obj.str("csrf").isNotBlank()) add(CookieRecord("bili_jct",obj.str("csrf")))
                    if(obj.num("mid")>0) add(CookieRecord("DedeUserID",obj.str("mid")))
                    if(obj.str("buvid3").isNotBlank()) add(CookieRecord("buvid3",obj.str("buvid3")))
                } else obj.filterKeys { it !in setOf("accessKey","accessToken","refresh","refreshToken","type","buvid","mid","name") }
                    .map { CookieRecord(it.key,(it.value as? JsonPrimitive)?.content ?: throw LoginFailure("Cookie 格式错误")) }
                else -> throw LoginFailure("Cookie 格式错误")
            }
            val apps=(obj["appCredentials"] as? JsonArray)?.map { json.decodeFromJsonElement<AppCredential>(it) } ?: run {
                val access=obj.str("accessToken").ifBlank { obj.str("accessKey") }
                if(access.isBlank()) emptyList() else listOf(AppCredential(obj.str("accessTokenPlatform").ifBlank { platform },access,obj.str("refreshToken").ifBlank { obj.str("refresh") },buvid=obj.str("buvid")))
            }
            require(cookies.isNotEmpty() || apps.isNotEmpty()) { "凭据为空" }
            LoginCandidate(cookies,apps,obj.num("mid").takeIf { it>0 },obj.str("name"),obj.str("face"),obj.str("webRefreshToken"),"JSON 导入")
        }
    }
}

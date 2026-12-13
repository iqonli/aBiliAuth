// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.login

import io.github.iqonli.abiliauth.data.*
import io.github.iqonli.abiliauth.network.*
import kotlinx.serialization.json.*

object CredentialImport {
    private val json=Json { ignoreUnknownKeys=true }
    fun parse(raw: String, platform: String = "android_hd"): List<LoginCandidate> = entries(raw,platform).map {it.getOrThrow()}
    fun entries(raw: String, platform: String = "android_hd"): List<Result<LoginCandidate>> {
        require(raw.length<=2_000_000) { "导入内容过大" }
        val text=raw.trim()
        if(!text.startsWith('{') && !text.startsWith('[')) return listOf(runCatching {LoginCandidate(parseCookieHeader(text),source="Cookie 导入")})
        val element=json.parseToJsonElement(text)
        val list=when(element) {
            is JsonArray -> if(element.isNotEmpty() && element.all {it is JsonObject && "name" in it && "value" in it}) JsonArray(listOf(buildJsonObject {put("cookies",element)})) else element
            is JsonObject -> (element["accounts"] as? JsonArray) ?: if(element.isNotEmpty() && element.keys.all {it.toLongOrNull()!=null}) JsonArray(element.map {(uid,value) ->
                val obj=value as? JsonObject ?: buildJsonObject {}
                buildJsonObject {put("outerMid",JsonPrimitive(uid));obj.forEach {(k,v) ->if(k!="outerMid") put(k,v)}}
            }) else JsonArray(listOf(element))
            else -> throw LoginFailure("JSON 格式错误")
        }
        require(list.size in 1..100) { "账号数量无效" }
        return list.map { item -> runCatching {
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
                } else obj.filterKeys {it in setOf("SESSDATA","bili_jct","DedeUserID","DedeUserID__ckMd5","sid","buvid3","buvid4","buvid_fp","ac_time_value")}
                    .map { CookieRecord(it.key,(it.value as? JsonPrimitive)?.content ?: throw LoginFailure("Cookie 格式错误")) }
                else -> throw LoginFailure("Cookie 格式错误")
            }
            val apps=(obj["appCredentials"] as? JsonArray)?.map { json.decodeFromJsonElement<AppCredential>(it) } ?: run {
                val access=obj.str("accessToken").ifBlank {obj.str("accessKey")}.ifBlank {obj.str("access_token")}
                if(access.isBlank()) emptyList() else listOf(AppCredential(obj.str("accessTokenPlatform").ifBlank {obj.str("platform")}.ifBlank {platform},access,obj.str("refreshToken").ifBlank {obj.str("refresh")}.ifBlank {obj.str("refresh_token")},buvid=obj.str("buvid")))
            }
            require(cookies.isNotEmpty() || apps.isNotEmpty()) { "凭据为空" }
            require(obj.str("mid").isBlank() || obj.str("mid").toLongOrNull()!=null) {"UID 无效"}
            val mids=listOfNotNull(original.str("outerMid").takeIf {it.isNotBlank()}?.toLongOrNull(),obj.str("mid").takeIf {it.isNotBlank()}?.toLongOrNull())+cookies.filter {it.name=="DedeUserID"}.map {it.value.toLongOrNull() ?: throw LoginFailure("Cookie UID 无效")}
            require(mids.all {it>0} && mids.distinct().size<=1) {"UID 不一致"}
            LoginCandidate(cookies,apps,mids.firstOrNull(),obj.str("name"),obj.str("face"),obj.str("webRefreshToken"),"JSON 导入")
        } }
    }
}

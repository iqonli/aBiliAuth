// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.network

import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.Response
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit

interface PassportApi {
    @GET suspend fun get(@Url url: String, @QueryMap params: Map<String,String> = emptyMap(), @HeaderMap headers: Map<String,String> = emptyMap()): Response<JsonObject>
    @FormUrlEncoded @POST suspend fun post(@Url url: String, @FieldMap fields: Map<String,@JvmSuppressWildcards String>, @HeaderMap headers: Map<String,String> = emptyMap()): Response<JsonObject>
}
const val PASSPORT = "https://passport.bilibili.com/"
const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
const val APP_UA = "Mozilla/5.0 BiliDroid/2.0.1 (bbcallen@gmail.com) os/android mobi_app/android_hd build/2001100 channel/master"

private val passportJson=Json {ignoreUnknownKeys=true}
private val baseHttp=OkHttpClient.Builder().connectTimeout(20,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).build()

/** Each login owns its jar. No credentials are read from the active account. */
class LoginHttp {
    private val jar = mutableListOf<Cookie>()
    val client: OkHttpClient = baseHttp.newBuilder()
        .cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = synchronized(jar) {
                cookies.forEach { fresh -> jar.removeAll { it.name == fresh.name && it.domain == fresh.domain && it.path == fresh.path }; jar.add(fresh) }
            }
            override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(jar) { jar.filter { it.expiresAt > System.currentTimeMillis() && it.matches(url) } }
        }).addInterceptor { chain ->
            val req = chain.request()
            chain.proceed(req.newBuilder().apply {
                if (req.header("User-Agent") == null) header("User-Agent",DESKTOP_UA)
                header("Referer",req.header("Referer") ?: "https://www.bilibili.com/")
            }.build())
        }.build()
    val api: PassportApi = Retrofit.Builder().baseUrl(PASSPORT).client(client)
        .addConverterFactory(passportJson.asConverterFactory("application/json".toMediaType())).build().create(PassportApi::class.java)
    fun cookies(): List<io.github.iqonli.abiliauth.data.CookieRecord> = synchronized(jar) {
        jar.map { io.github.iqonli.abiliauth.data.CookieRecord(it.name,it.value,it.domain,it.path,if(it.persistent) it.expiresAt else null,it.secure,it.httpOnly,it.hostOnly) }
    }
}
fun JsonObject.str(key: String): String = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
fun JsonObject.obj(key: String): JsonObject = get(key) as? JsonObject ?: buildJsonObject {}
fun JsonObject.num(key: String): Long = str(key).toLongOrNull() ?: 0
fun Response<JsonObject>.json(): JsonObject {
    if (!isSuccessful) throw LoginFailure("请求失败 HTTP ${code()}")
    return body() ?: throw LoginFailure("服务器响应为空")
}
open class LoginFailure(message: String): Exception(message)
fun JsonObject.checked(): JsonObject {
    if (str("code") != "0") throw LoginFailure("请求失败 ${str("code")}")
    return obj("data")
}

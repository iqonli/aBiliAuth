// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.authorization

import io.github.iqonli.abiliauth.network.*
import kotlinx.serialization.json.*

internal data class QrAuthorizationResponse(val code: Int = -1, val message: String = "")
internal data class AccountInfo(val isLogin: Boolean, val mid: Long, val uname: String)
internal data class Validation(val code: Int, val data: AccountInfo?)
internal data class SceneData(val location: String, val locationDiffers: Boolean, val transient: Boolean)
internal data class SceneResponse(val code: Int, val message: String, val data: SceneData?)

internal class PassportApi {
    private val api = LoginHttp().api
    private val defaultHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 BiliDroid/8.43.0 (bbcallen@gmail.com) os/android model/android mobi_app/android build/8430300 channel/master innerVer/8430300 osVer/15 network/2",
        "app-key" to AppSignUtils.ANDROID64_APP_KEY,
        "env" to "prod"
    )

    suspend fun validateCookieSession(cookie: String): Validation {
        val root = api.get("https://api.bilibili.com/x/web-interface/nav", headers = mapOf("Cookie" to cookie)).json()
        val d = root.obj("data")
        return Validation(root.str("code").toIntOrNull() ?: -1,
            AccountInfo(d.str("isLogin") == "true", d.num("mid"), d.str("uname")))
    }

    private fun result(root: JsonObject) =
        QrAuthorizationResponse(root.str("code").toIntOrNull() ?: -1, root.str("message"))

    suspend fun checkWebQrCode(p: Map<String, String>, headers: Map<String, String> = defaultHeaders) =
        result(api.get(PASSPORT + "x/passport-login/web/qrcode/check", p, headers).json())

    suspend fun getWebQrScene(p: Map<String, String>, headers: Map<String, String> = defaultHeaders): SceneResponse {
        val root = api.get(PASSPORT + "x/passport-login/web/qrcode/scene", p, headers).json()
        val d = root["data"] as? JsonObject
        return SceneResponse(root.str("code").toIntOrNull() ?: -1, root.str("message"),
            d?.let { SceneData(it.str("qrcode_location"),
                it.str("location_diff") == "true" || it.num("location_diff") == 1L,
                it.str("transient") == "true" || it.num("transient") == 1L) })
    }

    suspend fun confirmWebQrCode(p: Map<String, String>, headers: Map<String, String> = defaultHeaders) =
        result(api.post(PASSPORT + "x/passport-login/web/qrcode/confirm", p, headers).json())

    suspend fun confirmTvQrCode(
        p: Map<String, String>,
        buvidHeader: String,
        headers: Map<String, String> = defaultHeaders
    ): QrAuthorizationResponse = result(api.post(
        PASSPORT + "x/passport-tv-login/h5/qrcode/confirm",
        p,
        headers + mapOf("Origin" to "https://passport.bilibili.com", "Buvid" to buvidHeader)
    ).json())
}

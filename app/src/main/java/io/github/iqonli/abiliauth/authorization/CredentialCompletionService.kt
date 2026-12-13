// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.authorization

import android.content.Context
import io.github.iqonli.abiliauth.data.AppCredential
import io.github.iqonli.abiliauth.data.BiliAccount
import io.github.iqonli.abiliauth.login.LoginCandidate
import io.github.iqonli.abiliauth.login.LoginEngine
import io.github.iqonli.abiliauth.login.PiliPlusLoginIdentityStore
import io.github.iqonli.abiliauth.login.QrTicket
import io.github.iqonli.abiliauth.network.AppSignUtils
import io.github.iqonli.abiliauth.network.LoginFailure
import kotlinx.coroutines.delay

/**
 * Completes WEB/TV sessions using an existing Android-family APP credential.
 * The Bilibili QR is generated and confirmed with the selected account's access token.
 */
internal class CredentialCompletionService(context: Context) {
    private val login = LoginEngine(context)
    private val api = PassportApi()
    private val deviceBuvid = PiliPlusLoginIdentityStore.get(context).buvid

    suspend fun acquireWeb(account: BiliAccount, app: AppCredential, csrf: String): LoginCandidate {
        requireSource(account, app, csrf)
        val ticket = login.qr("web")
        val base = signedParams(ticket.key, app, csrf)

        requireSuccess(api.checkWebQrCode(base), "WEB 检查")
        val scene = api.getWebQrScene(base)
        requireSuccess(QrAuthorizationResponse(scene.code, scene.message), "WEB 场景")
        val transient = scene.data?.transient ?: false

        val confirm = api.confirmWebQrCode(signedParams(
            ticket.key, app, csrf,
            extra = mapOf(
                "transient" to transient.toString(),
                "env_key" to "",
                "verify_type" to "verify_tel",
                "verify_code" to "",
                "verify_key" to ""
            )
        ))
        requireSuccess(confirm, "WEB 授权确认")
        return poll(ticket)
    }

    suspend fun acquireTv(account: BiliAccount, app: AppCredential, csrf: String, buvid: String): LoginCandidate {
        requireSource(account, app, csrf)
        val ticket = login.qr("tv")
        val params = signedParams(
            ticket.key, app, csrf,
            codeField = "auth_code",
            extra = mapOf("scanning_type" to "1")
        )
        requireSuccess(api.confirmTvQrCode(params, buvid.ifBlank { app.buvid.ifBlank { deviceBuvid } }), "TV 授权确认")
        return poll(ticket)
    }

    private fun requireSource(account: BiliAccount, app: AppCredential, csrf: String) {
        require(app.platform in setOf("android_hd", "android", "android64")) {
            "当前 APP 凭据不能用于补全 WEB 或 TV"
        }
        require(app.accessToken.isNotBlank()) { "缺少 access_token" }
        require(csrf.isNotBlank()) { "缺少 bili_jct" }
        require(account.mid > 0L) { "UID 无效" }
    }

    private fun signedParams(
        key: String,
        app: AppCredential,
        csrf: String,
        codeField: String = "qrcode_key",
        extra: Map<String, String> = emptyMap()
    ): Map<String, String> {
        val params = mapOf(
            "access_key" to app.accessToken,
            codeField to key,
            "build" to "8430300",
            "csrf" to csrf,
            "disable_rcmd" to "0",
            "mobi_app" to "android",
            "platform" to "android",
            "statistics" to """{"appId":1,"platform":3,"version":"8.43.0","abtest":""}""",
            "ts" to AppSignUtils.getTimestamp().toString()
        ) + extra

        return when (app.platform) {
            "android_hd" -> AppSignUtils.signForAndroidHdLogin(params)
            "android" -> AppSignUtils.signForAndroidEncodedApi(params)
            "android64" -> AppSignUtils.signForAndroid64Login(params)
            else -> throw LoginFailure("Token 平台无效")
        }
    }

    private suspend fun poll(ticket: QrTicket): LoginCandidate {
        repeat(90) {
            delay(2_000)
            val result = login.poll(ticket)
            result.candidate?.let { return it }
            if (result.expired) throw LoginFailure("二维码已过期")
        }
        throw LoginFailure("获取凭据超时")
    }

    private fun requireSuccess(response: QrAuthorizationResponse, endpoint: String) {
        if (response.code == 0) return
        val reason = when (response.code) {
            -101 -> "登录已失效"
            86038 -> "二维码已过期"
            -111 -> "凭据校验失败"
            -400 -> "授权请求被拒绝 -400"
            else -> response.message.ifBlank { "授权失败 ${response.code}" }
        }
        throw LoginFailure("$endpoint：$reason")
    }
}

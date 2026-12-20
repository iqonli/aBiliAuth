// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.authorization

import android.content.Context
import io.github.iqonli.abiliauth.data.AppCredential
import io.github.iqonli.abiliauth.data.BiliAccount
import io.github.iqonli.abiliauth.data.CookieRecord
import io.github.iqonli.abiliauth.data.LoginCandidate
import io.github.iqonli.abiliauth.login.LoginEngine
import io.github.iqonli.abiliauth.login.PiliPlusLoginIdentityStore
import io.github.iqonli.abiliauth.login.QrTicket
import io.github.iqonli.abiliauth.network.AppSignUtils
import io.github.iqonli.abiliauth.network.LoginFailure
import io.github.iqonli.abiliauth.network.cookieHeader
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.delay
import java.io.IOException

/**
 * Executes one isolated acquisition attempt. The caller owns strategy ordering and retries:
 * every invocation creates a fresh target QR and uses exactly one APP credential + one cookie set.
 */
internal class AcquisitionDeferredException(message: String) : LoginFailure(message)
internal class AcquisitionIdentityMismatchException(message: String) : IllegalStateException(message)

internal class CredentialCompletionService(context: Context) {
    private val login = LoginEngine(context)
    private val api = PassportApi()
    private val deviceBuvid = PiliPlusLoginIdentityStore.get(context).buvid

    suspend fun acquire(
        target: String,
        account: BiliAccount,
        app: AppCredential,
        cookieSet: List<CookieRecord>
    ): LoginCandidate {
        require(account.mid > 0L) { "UID 无效" }
        require(app.platform in setOf("tv", "android_hd", "android", "android64")) { "Token 平台无效" }
        require(app.accessToken.isNotBlank()) { "缺少 access_token" }
        val csrf = cookieSet.singleOrNull { it.name == "bili_jct" && it.value.isNotBlank() }?.value
            ?: throw LoginFailure("Cookie 会话缺少唯一有效 bili_jct")
        val buvid = app.buvid.ifBlank {
            cookieSet.firstOrNull { it.name == "buvid3" && it.value.isNotBlank() }?.value.orEmpty().ifBlank { deviceBuvid }
        }
        val headers = clientHeaders(app.platform, buvid)

        return when (target) {
            "HD Token" -> {
                val ticket = login.qr("hd")
                val params = signedParams(ticket.key, app, csrf, "auth_code", mapOf("scanning_type" to "1"))
                confirmAndPoll(ticket, "HD 授权确认") { api.confirmTvQrCode(params, buvid, headers) }
            }
            "TV Token" -> {
                val ticket = login.qr("tv")
                val params = signedParams(ticket.key, app, csrf, "auth_code", mapOf("scanning_type" to "1"))
                confirmAndPoll(ticket, "TV 授权确认") { api.confirmTvQrCode(params, buvid, headers) }
            }
            "WEB Cookie" -> {
                val ticket = login.qr("web")
                val base = signedParams(ticket.key, app, csrf)
                requireSuccess(api.checkWebQrCode(base, headers), "WEB 检查")
                val scene = api.getWebQrScene(base, headers)
                requireSuccess(QrAuthorizationResponse(scene.code, scene.message), "WEB 场景")
                confirmAndPoll(ticket, "WEB 授权确认") {
                    api.confirmWebQrCode(
                        signedParams(
                            ticket.key, app, csrf,
                            extra = mapOf(
                                "transient" to (scene.data?.transient ?: false).toString(),
                                "env_key" to "",
                                "verify_type" to "verify_tel",
                                "verify_code" to "",
                                "verify_key" to ""
                            )
                        ),
                        headers
                    )
                }
            }
            else -> throw LoginFailure("未知凭证目标：$target")
        }
    }

    /**
     * Cookie-only TV/HD confirmation fallback. WEB scan confirmation requires access_key,
     * so WEB attempts use each cookie session together with each available APP token instead.
     */
    suspend fun acquireWithCookie(
        target: String,
        account: BiliAccount,
        cookieSet: List<CookieRecord>
    ): LoginCandidate {
        require(target == "HD Token" || target == "TV Token") { "该目标不支持 Cookie 单独授权" }
        val csrf = cookieSet.singleOrNull { it.name == "bili_jct" && it.value.isNotBlank() }?.value
            ?: throw LoginFailure("Cookie 会话缺少唯一 bili_jct")
        val uid = cookieSet.singleOrNull { it.name == "DedeUserID" && it.value.isNotBlank() }?.value?.toLongOrNull()
        if (uid != account.mid) throw LoginFailure("Cookie 会话 UID 不匹配")
        val validationCookie = cookieHeader(cookieSet, "https://api.bilibili.com/x/web-interface/nav".toHttpUrl())
        if (validationCookie.isBlank()) throw LoginFailure("Cookie 会话不适用于 B 站验证接口")
        val validation = api.validateCookieSession(validationCookie)
        if (validation.code == -412) throw AcquisitionDeferredException("Cookie 验证触发 B 站风控限流，已暂停后续授权尝试")
        val info = validation.data
        if (validation.code != 0 || info == null || !info.isLogin || info.mid != account.mid) {
            throw LoginFailure("Cookie 会话验证失败或 UID 不匹配")
        }
        val buvid = cookieSet.firstOrNull { it.name == "buvid3" && it.value.isNotBlank() }?.value
            .orEmpty().ifBlank { deviceBuvid }
        val ticket = login.qr(if (target == "HD Token") "hd" else "tv")
        val params = AppSignUtils.signForAndroidHdLogin(
            mapOf(
                "access_key" to "",
                "auth_code" to ticket.key,
                "build" to "2001100",
                "csrf" to csrf,
                "disable_rcmd" to "0",
                "local_id" to "0",
                "mobi_app" to "android_hd",
                "platform" to "android",
                "statistics" to """{"appId":5,"platform":3,"version":"2.0.1","abtest":""}""",
                "ts" to AppSignUtils.getTimestamp().toString(),
                "scanning_type" to "1"
            )
        )
        val passportCookie = cookieHeader(cookieSet, "https://passport.bilibili.com/x/passport-tv-login/h5/qrcode/confirm".toHttpUrl())
        val headers = clientHeaders("android_hd", buvid) + (if (passportCookie.isBlank()) emptyMap() else mapOf("Cookie" to passportCookie))
        return confirmAndPoll(ticket, "$target Cookie 授权确认") {
            api.confirmTvQrCode(params, buvid, headers)
        }
    }

    private fun clientHeaders(platform: String, buvid: String): Map<String, String> {
        val ua = when (platform) {
            "android_hd" -> "Mozilla/5.0 BiliDroid/2.0.1 (bbcallen@gmail.com) os/android model/android mobi_app/android_hd build/2001100 channel/master innerVer/2001100 osVer/14 network/2"
            else -> "Mozilla/5.0 BiliDroid/8.43.0 (bbcallen@gmail.com) os/android model/android mobi_app/android build/8430300 channel/master innerVer/8430300 osVer/15 network/2"
        }
        return mapOf(
            "User-Agent" to ua,
            "app-key" to platform,
            "env" to "prod",
            "Origin" to "https://passport.bilibili.com",
            "Buvid" to buvid
        )
    }

    private fun signedParams(
        key: String,
        app: AppCredential,
        csrf: String,
        codeField: String = "qrcode_key",
        extra: Map<String, String> = emptyMap()
    ): Map<String, String> {
        val hd = app.platform == "android_hd"
        val params = mapOf(
            "access_key" to app.accessToken,
            codeField to key,
            "build" to if (hd) "2001100" else "8430300",
            "csrf" to csrf,
            "disable_rcmd" to "0",
            "mobi_app" to if (hd) "android_hd" else "android",
            "platform" to "android",
            "statistics" to if (hd)
                """{"appId":5,"platform":3,"version":"2.0.1","abtest":""}"""
            else
                """{"appId":1,"platform":3,"version":"8.43.0","abtest":""}""",
            "ts" to AppSignUtils.getTimestamp().toString()
        ) + extra

        return when (app.platform) {
            "tv" -> AppSignUtils.signForTvApi(params)
            "android_hd" -> AppSignUtils.signForAndroidHdLogin(params)
            "android" -> AppSignUtils.signForAndroidEncodedApi(params)
            "android64" -> AppSignUtils.signForAndroid64Login(params)
            else -> throw LoginFailure("Token 平台无效")
        }
    }

    private suspend fun confirmAndPoll(
        ticket: QrTicket,
        endpoint: String,
        request: suspend () -> QrAuthorizationResponse
    ): LoginCandidate {
        val response = try {
            request()
        } catch (e: IOException) {
            // The server may have accepted the confirmation before the connection was lost.
            // Resolve this exact ticket before allowing the caller to move to another strategy.
            return resolveTicket(ticket)
        } catch (e: LoginFailure) {
            val httpCode = Regex("HTTP (\\d+)").find(e.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            when {
                httpCode == 429 -> throw AcquisitionDeferredException("触发 HTTP 429 限流，已暂停后续授权尝试")
                httpCode != null && httpCode in 500..599 -> return resolveTicket(ticket)
                else -> throw e
            }
        }
        requireSuccess(response, endpoint)
        return resolveTicket(ticket)
    }

    private suspend fun resolveTicket(ticket: QrTicket): LoginCandidate = try {
        poll(ticket)
    } catch (e: IOException) {
        throw AcquisitionDeferredException("二维码状态暂时无法确认，已停止切换授权路径，请稍后重试")
    } catch (e: LoginFailure) {
        if (e.message?.contains("HTTP 429") == true || e.message?.contains("HTTP 5") == true) {
            throw AcquisitionDeferredException("二维码状态查询受到服务端限流或错误影响，已停止切换授权路径")
        }
        throw e
    }

    private suspend fun poll(ticket: QrTicket): LoginCandidate {
        repeat(90) {
            delay(2_000)
            val result = login.poll(ticket)
            result.candidate?.let { return it }
            if (result.expired) throw LoginFailure("二维码已过期")
        }
        throw AcquisitionDeferredException("二维码状态超过等待时限，结果未知，已停止切换授权路径")
    }

    private fun requireSuccess(response: QrAuthorizationResponse, endpoint: String) {
        if (response.code == 0) return
        val reason = when (response.code) {
            -101 -> "登录已失效"
            86038 -> "二维码已过期"
            -111 -> "凭据校验失败"
            -400 -> "授权请求被拒绝 -400"
            -412 -> throw AcquisitionDeferredException("B 站触发风控限流 -412，已暂停后续授权尝试")
            else -> response.message.ifBlank { "授权失败 ${response.code}" }
        }
        throw LoginFailure("$endpoint：$reason")
    }
}

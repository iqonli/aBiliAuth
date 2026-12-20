// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.network

import io.github.iqonli.abiliauth.data.AppCredential

open class AppCredentialRejected(message: String): LoginFailure(message)
class AppCredentialIdentityMismatch(message: String): AppCredentialRejected(message)

/** Same validation contract as stage 1 AuthViewModel.validateApp; no login protocol changes. */
suspend fun validateAppCredential(app: AppCredential,mid: Long?=null): Long {
    val params=mapOf("access_key" to app.accessToken,"ts" to AppSignUtils.getTimestamp().toString())
    val signed=when(app.platform) {
        "tv" -> AppSignUtils.signForTvApi(params)
        "android_hd" -> AppSignUtils.signForAndroidHdLogin(params)
        "android" -> AppSignUtils.signForAndroidEncodedApi(params)
        "android64" -> AppSignUtils.signForAndroid64Login(params)
        else -> throw LoginFailure("Token 平台无效")
    }
    val response=LoginHttp().api.get("https://passport.bilibili.com/api/oauth2/info",signed).json()
    val code=response.str("code")
    if(code != "0") {
        if(code == "-101") throw AppCredentialRejected("Token 已失效")
        throw LoginFailure("请求失败 $code")
    }
    val verified=response.obj("data").num("mid")
    return validateCredentialMid(verified, mid)
}

/** Distinguishes malformed success responses from credentials belonging to another account. */
internal fun validateCredentialMid(verified: Long, expectedMid: Long?): Long {
    if (verified <= 0) throw LoginFailure("Token 验证响应缺少有效 UID")
    if (expectedMid != null && verified != expectedMid) throw AppCredentialIdentityMismatch("Token UID 不一致")
    return verified
}

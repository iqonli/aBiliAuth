// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.network

import io.github.iqonli.abiliauth.data.AppCredential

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
    val data=LoginHttp().api.get("https://passport.bilibili.com/api/oauth2/info",signed).json().checked()
    val verified=data.num("mid")
    if(verified<=0 || (mid!=null && verified!=mid)) throw LoginFailure("Token UID 不一致")
    return verified
}

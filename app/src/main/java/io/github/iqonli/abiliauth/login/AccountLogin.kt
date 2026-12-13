// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.login

import io.github.iqonli.abiliauth.data.*
import io.github.iqonli.abiliauth.network.*
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Validation has an explicit Cookie header and a fresh network jar. */
suspend fun validateCandidate(candidate: LoginCandidate): BiliAccount {
    val url="https://api.bilibili.com/x/web-interface/nav".toHttpUrl()
    val header=cookieHeader(candidate.cookies,url)
    if(header.isBlank()) throw LoginFailure("缺少 WEB Cookie")
    val d=LoginHttp().api.get(url.toString(),headers=mapOf("Cookie" to header)).json().checked()
    if(d.str("isLogin")!="true" || d.num("mid")<=0) throw LoginFailure("登录已失效")
    val mid=d.num("mid")
    if(candidate.mid!=null && candidate.mid!=mid) throw LoginFailure("账号 UID 不一致")
    candidate.cookies.filter { it.name=="DedeUserID" }.forEach { if(it.value.toLongOrNull()!=mid) throw LoginFailure("Cookie UID 不一致") }
    return BiliAccount(mid,d.str("uname"),d.str("face"),cookies=candidate.cookies,
        appCredentials=candidate.apps,webRefreshToken=candidate.webRefreshToken,source=candidate.source,webState="已登录")
}

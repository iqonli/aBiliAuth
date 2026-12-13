// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.web

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
object OAuthReturnPolicy {
    fun expectedState(raw: String,depth: Int=0): String? {
        if(depth>3) return null
        val u=raw.toHttpUrlOrNull() ?: return null
        if(u.host !in setOf("passport.bilibili.com","graph.qq.com","xui.ptlogin2.qq.com","ui.ptlogin2.qq.com","openmobile.qq.com")) return null
        u.queryParameter("csrf_state")?.takeIf {it.isNotBlank()}?.let {return it}
        for(key in listOf("redirect_uri","redirect_url","s_url","u1")) {
            u.queryParameter(key)?.let {expectedState(it,depth+1)}?.let {return it}
        }
        return null
    }
    fun validate(raw: String,expected: String?): String {
        val u=raw.trim().toHttpUrlOrNull() ?: throw IllegalArgumentException("回调链接无效")
        require(u.scheme=="https" && u.host=="passport.bilibili.com" && u.port==443 && u.encodedPath=="/pc/passport/snsLogin") {"不是 QQ 登录回调"}
        require(u.username.isEmpty() && u.password.isEmpty() && u.fragment==null)
        require(u.queryParameterValues("csrf_state").size==1 && !expected.isNullOrBlank() && u.queryParameter("csrf_state")==expected) {"回调与本次登录不一致"}
        require(u.queryParameter("sns_platform")=="qq" && !u.queryParameter("code").isNullOrBlank()) {"回调参数不完整"}
        return u.toString()
    }
}

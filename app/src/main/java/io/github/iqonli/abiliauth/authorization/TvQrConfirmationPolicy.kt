// SPDX-License-Identifier: GPL-3.0-only
// Adapted from BiliPai 1df2f37e78d8c64a4238fecf0f6eb38934241d8b. See NOTICE.md.
package io.github.iqonli.abiliauth.authorization



/** Keep the confirmation Cookie and form CSRF tied to the same account snapshot. */
internal fun buildTvQrConfirmationCookie(
    sessData: String,
    csrf: String,
    mid: Long?,
    buvid3: String? = null,
): String {
    require(sessData.isNotBlank()) { "缺少 WEB Cookie" }
    require(csrf.isNotBlank()) { "缺少 bili_jct" }
    require(listOf(sessData, csrf).all { value ->
        value.all { it.code in 0x21..0x7e && it != ';' && it != '"' && it != '\\' }
    }) { "凭据格式无效" }
    return buildString {
        append("SESSDATA=").append(sessData)
        append("; bili_jct=").append(csrf)
        mid?.takeIf { it > 0L }?.let { append("; DedeUserID=").append(it) }
        // Official scan page runs in the app WebView, whose full cookie jar includes buvid3;
        // passport risk control rejects the minimal cookie with -400 "请求错误".
        buvid3?.takeIf { it.isNotBlank() }?.let { append("; buvid3=").append(it) }
    }
}

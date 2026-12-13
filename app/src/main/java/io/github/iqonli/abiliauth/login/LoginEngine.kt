// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.login

import io.github.iqonli.abiliauth.data.*
import io.github.iqonli.abiliauth.network.*
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.net.URI
import java.net.URLDecoder
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import java.util.Base64

class CaptchaNeeded(val gt: String, val challenge: String, val token: String): Exception()
class RiskNeeded(val params: Map<String,String>, val referer: String): Exception()
data class CaptchaAnswer(val challenge: String, val validate: String, val seccode: String) {
    override fun toString() = "CaptchaAnswer()"
}
data class QrTicket(val key: String, val url: String, val mode: String)
data class QrPoll(val candidate: LoginCandidate? = null, val message: String = "等待扫码", val expired: Boolean = false)

/** Login protocols adapted from BiliPai LoginViewModel and its standalone parameter policies. */
class LoginEngine(context: android.content.Context? = null) {
    private val http = LoginHttp()
    private val api = http.api
    private val identity = if(context==null) createPiliPlusLoginIdentity() else PiliPlusLoginIdentityStore.get(context)
    private var captchaToken = ""
    var answer: CaptchaAnswer? = null
    private fun appHeaders() = mapOf("User-Agent" to APP_UA,"buvid" to identity.buvid,"app-key" to "android_hd","env" to "prod")
    private fun signed(p: Map<String,String>) = AppSignUtils.signForAndroidHdLogin(p)
    private fun captcha(url: String): Nothing {
        val p = query(url)
        val gt = p["gee_gt"].orEmpty(); val challenge=p["gee_challenge"].orEmpty()
        val token = p["recaptcha_token"].orEmpty()
        if (gt.isBlank() || challenge.isBlank() || token.isBlank()) throw LoginFailure("验证码参数缺失")
        captchaToken=token
        throw CaptchaNeeded(gt,challenge,token)
    }
    suspend fun fallbackCaptcha(): Nothing {
        val p=api.post(PASSPORT+"x/safecenter/captcha/pre",emptyMap()).json().checked()
        captchaToken=p.str("recaptcha_token")
        if(p.str("gee_gt").isBlank() || p.str("gee_challenge").isBlank() || captchaToken.isBlank()) throw LoginFailure("验证码获取失败")
        throw CaptchaNeeded(p.str("gee_gt"),p.str("gee_challenge"),captchaToken)
    }
    suspend fun qr(mode: String): QrTicket {
        answer=null
        if(mode=="web") {
            val d=api.get(PASSPORT+"x/passport-login/web/qrcode/generate").json().checked()
            return QrTicket(d.str("qrcode_key"),d.str("url"),mode)
        }
        val p=if(mode=="hd") signed(mapOf("local_id" to "0","platform" to "android","mobi_app" to "android_hd","ts" to AppSignUtils.getTimestamp().toString())) else
            AppSignUtils.signForTvLogin(mapOf("appkey" to AppSignUtils.TV_APP_KEY,"local_id" to "0","ts" to AppSignUtils.getTimestamp().toString()))
        val d=if(mode=="hd") api.getTvLikePost("x/passport-tv-login/qrcode/auth_code",p).checked() else api.post(PASSPORT+"x/passport-tv-login/qrcode/auth_code",p).json().checked()
        return QrTicket(d.str("auth_code"),d.str("url"),mode)
    }
    // HD endpoints use POST with query parameters, matching the upstream contract.
    private suspend fun PassportApi.getTvLikePost(path: String,p: Map<String,String>): JsonObject {
        val u=(PASSPORT+path).toHttpUrl().newBuilder().apply { p.forEach { (k,v) -> addQueryParameter(k,v) } }.build().toString()
        return post(u,emptyMap(),appHeaders()).json()
    }
    suspend fun poll(ticket: QrTicket): QrPoll {
        if(ticket.mode=="web") {
            val root=api.get(PASSPORT+"x/passport-login/web/qrcode/poll",mapOf("qrcode_key" to ticket.key)).json()
            val d=root.checked()
            return when(d.num("code")) {
                0L -> QrPoll(candidate=fromData(d,"web","WEB 二维码"))
                86038L -> QrPoll(message="二维码已过期",expired=true)
                86090L -> QrPoll(message="等待确认")
                86101L -> QrPoll()
                else -> throw LoginFailure("扫码失败 ${d.str("code")}")
            }
        }
        val p=if(ticket.mode=="hd") signed(mapOf("auth_code" to ticket.key,"local_id" to "0","ts" to AppSignUtils.getTimestamp().toString())) else
            AppSignUtils.signForTvLogin(mapOf("appkey" to AppSignUtils.TV_APP_KEY,"auth_code" to ticket.key,"local_id" to "0","ts" to AppSignUtils.getTimestamp().toString()))
        val root=if(ticket.mode=="hd") api.getTvLikePost("x/passport-tv-login/qrcode/poll",p) else api.post(PASSPORT+"x/passport-tv-login/qrcode/poll",p).json()
        return when(root.num("code")) {
            0L -> QrPoll(candidate=fromData(root.obj("data"),if(ticket.mode=="hd") "android_hd" else "tv","${ticket.mode.uppercase()} 二维码"))
            86038L -> QrPoll(message="二维码已过期",expired=true)
            86039L,86090L -> QrPoll(message="等待确认")
            86101L -> QrPoll()
            else -> throw LoginFailure("扫码失败 ${root.str("code")}")
        }
    }
    suspend fun sendSms(phone: String,cid: Int): String {
        val now=System.currentTimeMillis()
        val p=buildAndroidSmsSendParams(phone,cid,captchaToken,answer?.challenge,answer?.validate,answer?.seccode,
            identity.buvid,AppSignUtils.createLoginSessionId(identity.buvid,now),now/1000)
        val root=api.post(PASSPORT+"x/passport-login/sms/send",signed(p),appHeaders()).json()
        val d=root.obj("data")
        if(d.str("recaptcha_url").isNotBlank()) captcha(d.str("recaptcha_url"))
        if(root.num("code")==-105L || (root.num("code")==0L && d.str("captcha_key").isBlank())) fallbackCaptcha()
        return root.checked().str("captcha_key").also { if(it.isBlank()) throw LoginFailure("短信发送失败") }
    }
    suspend fun sms(phone: String,cid: Int,code: String,key: String): LoginCandidate {
        require(code.matches(Regex("[0-9]{4,8}"))) { "验证码格式错误" }
        val pub=api.get(PASSPORT+"x/passport-login/web/key").json().checked().str("key")
        val p=buildAndroidSmsLoginParams(phone,cid,code.toInt(),key,identity.buvid,identity.deviceId,rsa(createPiliPlusRandomString(16),pub),AppSignUtils.getTimestamp()) +
            ("code" to code)
        return loginResponse(api.post(PASSPORT+"x/passport-login/login/sms",signed(p),appHeaders()).json(),"短信登录")
    }
    suspend fun password(username: String,password: String): LoginCandidate {
        val k=api.get(PASSPORT+"x/passport-login/web/key").json().checked()
        val p=buildAndroidPasswordLoginParams(username,rsa(k.str("hash")+password,k.str("key")),captchaToken,
            answer?.challenge,answer?.validate,answer?.seccode,identity.buvid,identity.deviceId,rsa(createPiliPlusRandomString(16),k.str("key")),AppSignUtils.getTimestamp())
        return loginResponse(api.post(PASSPORT+"x/passport-login/oauth2/login",signed(p),appHeaders()).json(),"密码登录")
    }
    private fun loginResponse(root: JsonObject,source: String): LoginCandidate {
        val d=root.obj("data")
        if(root.num("code")==-105L && d.str("url").isNotBlank()) captcha(d.str("url"))
        root.checked()
        if(d.num("status") in listOf(2L,3L) && d.str("url").isNotBlank()) throw RiskNeeded(query(d.str("url")),d.str("url"))
        if(d.num("status")!=0L) throw LoginFailure("登录需要验证 ${d.str("status")}")
        return fromData(d,"android_hd",source)
    }
    suspend fun riskInfo(risk: RiskNeeded): String {
        val d=api.get(PASSPORT+"x/safecenter/user/info",mapOf("tmp_code" to risk.params.getValue("tmp_token"))).json().checked().obj("account_info")
        return d.str("hide_tel").ifBlank { "手机号验证" }
    }
    suspend fun sendRisk(risk: RiskNeeded): String {
        val p=mapOf("disable_rcmd" to "0","sms_type" to "loginTelCheck","tmp_code" to risk.params.getValue("tmp_token"),
            "recaptcha_token" to captchaToken,"gee_challenge" to (answer?.challenge ?: ""),"gee_validate" to (answer?.validate ?: ""),"gee_seccode" to (answer?.seccode ?: ""))
        return api.post(PASSPORT+"x/safecenter/common/sms/send",signed(p),mapOf("Referer" to risk.referer)).json().checked().str("captcha_key")
    }
    suspend fun verifyRisk(risk: RiskNeeded,key: String,code: String): LoginCandidate {
        val p=mapOf("type" to "loginTelCheck","code" to code,"tmp_code" to risk.params.getValue("tmp_token"),"request_id" to risk.params.getValue("request_id"),"source" to risk.params.getOrDefault("source","risk"),"captcha_key" to key)
        val exchange=api.post(PASSPORT+"x/safecenter/login/tel/verify",signed(p),mapOf("Referer" to risk.referer)).json().checked().str("code")
        if(exchange.isBlank()) throw LoginFailure("验证失败")
        val fields=mapOf("build" to "2001100","buvid" to identity.buvid,"code" to exchange,"disable_rcmd" to "0","grant_type" to "authorization_code","local_id" to identity.buvid,"mobi_app" to "android_hd","platform" to "android")
        return loginResponse(api.post(PASSPORT+"x/passport-login/oauth2/access_token",signed(fields),appHeaders()).json(),"密码登录")
    }
    private fun fromData(d: JsonObject,platform: String,source: String): LoginCandidate {
        val listed=(d.obj("cookie_info")["cookies"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map {
            CookieRecord(it.str("name"),it.str("value"),expiresAt=it.num("expires").takeIf { e -> e>0 }?.times(1000),httpOnly=it.num("http_only")==1L)
        }
        val token=d.obj("token_info").ifEmpty { d }
        val access=token.str("access_token")
        val apps=if(access.isBlank()) emptyList() else listOf(AppCredential(platform,access,token.str("refresh_token").ifBlank { d.str("refresh_token") },token.num("expires_in").takeIf { it>0 }?.let { System.currentTimeMillis()+it*1000 },buvid=identity.buvid,deviceId=identity.deviceId))
        return LoginCandidate(mergeCookies(http.cookies(),listed),apps,d.num("mid").takeIf { it>0 },webRefreshToken=if(platform=="web") d.str("refresh_token") else "",source=source)
    }
}
fun query(url: String): Map<String,String> = URI(url).rawQuery.orEmpty().split('&').mapNotNull {
    val p=it.split('=',limit=2); if(p.size!=2) null else URLDecoder.decode(p[0],"UTF-8") to URLDecoder.decode(p[1],"UTF-8")
}.toMap()
private fun rsa(value: String,pem: String): String {
    val bytes=Base64.getDecoder().decode(pem.replace(Regex("-----[^-]+-----"),"").replace(Regex("\\s"),""))
    val key=KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes))
    return Base64.getEncoder().encodeToString(Cipher.getInstance("RSA/ECB/PKCS1Padding").run { init(Cipher.ENCRYPT_MODE,key); doFinal(value.toByteArray()) })
}

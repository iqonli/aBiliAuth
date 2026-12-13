// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.iqonli.abiliauth.AuthApplication
import io.github.iqonli.abiliauth.data.*
import io.github.iqonli.abiliauth.login.*
import io.github.iqonli.abiliauth.network.*
import io.github.iqonli.abiliauth.transfer.TransferReceiver
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.util.UUID

class AuthViewModel(application: Application): AndroidViewModel(application) {
    val repository=(application as AuthApplication).accounts
    val accounts=repository.state
    var engine=LoginEngine(application); private set
    private val mutable=MutableStateFlow(UiState())
    val ui=mutable.asStateFlow()
    private var task: Job?=null
    private var epoch=0
    var captchaInFlight=false
    private var retry: (suspend ()->Unit)?=null
    private var risk: RiskNeeded?=null
    private var riskKey=""
    private var smsKey=""
    private var smsPhone=""
    private var smsCid=86
    @Volatile var activateQr=false
    @Volatile var requiredMid: Long? = null
    var receiver: TransferReceiver?=null; private set

    private fun enforceRequiredMid(mid: Long) {
        val expected = requiredMid ?: return
        if (mid != expected) throw LoginFailure("UID 与当前账号不一致：$mid")
    }
    init { load() }
    fun load() { action {
        repository.load();mutable.update { it.copy(loaded=true,error="") }
    } }
    fun message(text: String) { mutable.update { it.copy(error=text) } }
    fun clearMessage() { mutable.update { it.copy(error="",notice="") } }
    fun resetLogin() {
        epoch++;task?.cancel();captchaInFlight=false;retry=null;risk=null;riskKey="";smsKey="";receiver=null;engine=LoginEngine(getApplication())
        mutable.update { it.copy(busy=false,captcha=null,qrUrl="",qrStatus="",riskPhone="",smsSent=false,notice="",error="",saved=false,transferText="") }
    }
    fun prepareLogin(mode: String) { resetLogin();if(mode in listOf("tv","hd","web")) qr(mode);if(mode=="transfer") beginTransfer() }
    fun activate(mid: Long) = action { repository.activate(mid) }
    fun move(mid: Long,direction: Int) = action { repository.move(mid,direction) }
    fun remove(mid: Long) = action { repository.remove(mid) }
    fun rename(mid: Long,alias: String,note: String) = action { repository.rename(mid,alias,note) }
    private fun action(block: suspend ()->Unit) {
        if(mutable.value.busy) return
        mutable.update { it.copy(busy=true,error="",notice="") }
        val currentEpoch=epoch
        task=viewModelScope.launch(Dispatchers.IO) {
            try { block() }
            catch(e: CancellationException) { throw e }
            catch(e: CaptchaNeeded) { mutable.update { it.copy(captcha=e) } }
            catch(e: RiskNeeded) {
                if(e.params["tmp_token"].isNullOrBlank() || e.params["request_id"].isNullOrBlank()) message("验证参数缺失")
                else { risk=e;retry=null;val name=runCatching { engine.riskInfo(e) }.getOrDefault("手机号验证");mutable.update { it.copy(riskPhone=name) } }
            }
            catch(e: Exception) { message(when(e) {
                is LoginFailure,is StorageException -> e.message ?: "操作失败"
                is IOException -> "网络连接失败"
                is IllegalArgumentException -> "数据格式错误"
                else -> "操作失败"
            }) }
            finally { if(epoch==currentEpoch) mutable.update { it.copy(busy=false) } }
        }
    }
    private fun retryable(block: suspend ()->Unit) { retry=block;action(block) }
    fun captchaCompleted(answer: CaptchaAnswer) {
        captchaInFlight=false;engine.answer=answer;mutable.update { it.copy(captcha=null) }
        retry?.let { action(it) }
    }
    fun captchaCancelled() { captchaInFlight=false;mutable.update { it.copy(captcha=null,error="验证已取消") } }
    private suspend fun store(candidate: LoginCandidate,activate: Boolean) {
        val account=validateAll(candidate)
        enforceRequiredMid(account.mid)
        currentCoroutineContext().ensureActive()
        repository.save(account,activate)
        retry=null;mutable.update { it.copy(saved=true,qrStatus="登录成功",notice="已保存 ${account.displayName}") }
    }
    private suspend fun validateAll(candidate: LoginCandidate): BiliAccount {
        val hasWeb=candidate.cookies.any {it.name=="SESSDATA"}
        val account=if(hasWeb) validateCandidate(candidate) else validateApp(candidate)
        (if(hasWeb) candidate.apps else candidate.apps.drop(1)).forEach {app ->validateAppCredential(app,account.mid)}
        return account.copy(appCredentials=account.appCredentials.map {it.copy(state="已验证")})
    }
    private suspend fun validateApp(candidate: LoginCandidate): BiliAccount {
        val app=candidate.apps.firstOrNull() ?: throw LoginFailure("凭据为空")
        val mid=validateAppCredential(app,candidate.mid)
        return BiliAccount(mid,candidate.name,appCredentials=candidate.apps,source=candidate.source,webState="未添加")
    }
    fun qr(mode: String,activate: Boolean=false) = action {
        val ticket=engine.qr(mode)
        if(ticket.url.isBlank() || ticket.key.isBlank()) throw LoginFailure("二维码为空")
        mutable.update { it.copy(qrUrl=ticket.url,qrStatus="等待扫码",busy=false) }
        val deadline=System.currentTimeMillis()+180_000
        while(System.currentTimeMillis()<deadline) {
            delay(2000)
            val p=engine.poll(ticket)
            mutable.update { it.copy(qrStatus=p.message) }
            if(p.candidate!=null) {
                mutable.update { it.copy(busy=true) }
                store(p.candidate,activateQr);return@action
            }
            if(p.expired) return@action
        }
        mutable.update { it.copy(qrStatus="二维码已过期") }
    }
    fun password(username: String,password: String,activate: Boolean) {
        if(username.isBlank() || password.isBlank()) { message("账号和密码不能为空");return }
        retryable { store(engine.password(username.trim(),password),activate) }
    }
    fun sendSms(phone: String,cid: String) {
        if(phone.isBlank() || cid.toIntOrNull()==null) { message("手机号或区号无效");return }
        smsPhone=phone.trim();smsCid=cid.toInt()
        retryable { smsKey=engine.sendSms(smsPhone,smsCid);mutable.update { it.copy(smsSent=true,notice="验证码已发送") } }
    }
    fun sms(code: String,activate: Boolean) {
        if(smsKey.isBlank()) { message("尚未获取验证码");return }
        retryable { store(engine.sms(smsPhone,smsCid,code,smsKey),activate) }
    }
    fun sendRisk() {
        val r=risk ?: return
        engine.answer=null
        retry={ riskKey=engine.sendRisk(r);mutable.update { it.copy(notice="验证码已发送") } }
        action { engine.fallbackCaptcha() }
    }
    fun verifyRisk(code: String,activate: Boolean) {
        val r=risk ?: return
        if(riskKey.isBlank() || code.isBlank()) { message("尚未获取验证码");return }
        retryable { store(engine.verifyRisk(r,riskKey,code),activate) }
    }
    fun stageImport(raw: String,platform: String) {mutable.update {it.copy(pendingImport=raw,pendingImportPlatform=platform)}}
    fun clearStagedImport() {mutable.update {it.copy(pendingImport="")}}
    fun importText(raw: String,activate: Boolean,platform: String) = importBatch(raw,activate,platform,true)
    private fun importBatch(raw: String,activate: Boolean,platform: String,verify: Boolean) = action {
        val backup=runCatching {io.github.iqonli.abiliauth.data.BackupCodec.json.parseToJsonElement(raw) as? kotlinx.serialization.json.JsonObject}.getOrNull()
        if(backup?.get("format")?.toString()=="\"abiliauth-account-backup\"") {
            val decoded=io.github.iqonli.abiliauth.data.BackupCodec.decode(raw)
            decoded.accounts.forEach {enforceRequiredMid(it.mid)}
            repository.restore(decoded,io.github.iqonli.abiliauth.data.ImportConflict.KEEP_METADATA,false)
            if(activate) decoded.accounts.lastOrNull()?.let {repository.activate(it.mid)}
            mutable.update {it.copy(saved=true,notice="已恢复 ${decoded.accounts.size} 个账号")}
            return@action
        }
        val failures=mutableListOf<String>();var count=0
        CredentialImport.entries(raw,platform).forEachIndexed {index,result ->
            try {
                val c=result.getOrThrow()
                val account=if(verify) validateAll(c) else {
                    val mid=c.mid ?: throw LoginFailure("缺少 UID 或 DedeUserID")
                    BiliAccount(mid,c.name,c.face,cookies=c.cookies,appCredentials=c.apps,webRefreshToken=c.webRefreshToken,source="手动保存",webState="未验证")
                }
                enforceRequiredMid(account.mid)
                repository.save(account,activate)
                count++
            } catch(e: CancellationException) {throw e}
            catch(e: Exception) {failures+="第 ${index+1} 项：${if(e is LoginFailure || (e is IllegalArgumentException && e !is kotlinx.serialization.SerializationException) || e is StorageException) e.message ?: "导入失败" else "导入失败"}"}
        }
        mutable.update {it.copy(saved=count>0,notice="已导入 $count 个，失败 ${failures.size} 个",error=failures.joinToString("\n"))}
    }
    fun capture(cookies: List<CookieRecord>,activate: Boolean) = action { store(LoginCandidate(cookies,source="网页登录"),activate) }
    fun manualApp(mid: String,token: String,refresh: String,platform: String,activate: Boolean) = action {
        if(token.isBlank()) throw LoginFailure("Token 为空")
        store(LoginCandidate(emptyList(),listOf(AppCredential(platform,token.trim(),refresh.trim())),mid.toLongOrNull(),source="APP 凭据导入"),activate)
    }
    fun saveUnverified(raw: String,platform: String,activate: Boolean)=importBatch(raw,activate,platform,false)
    fun saveAppUnverified(mid: String,token: String,refresh: String,platform: String,activate: Boolean)=action {
        val uid=mid.toLongOrNull() ?: throw LoginFailure("缺少 UID")
        require(uid>0 && token.isNotBlank()) {"UID 或 Token 为空"}
        enforceRequiredMid(uid)
        repository.save(BiliAccount(uid,appCredentials=listOf(AppCredential(platform,token,refresh)),webState="未添加",source="手动保存"),activate)
        mutable.update {it.copy(saved=true,notice="已保存")}
    }
    fun beginTransfer() = action {
        receiver=TransferReceiver();mutable.update { it.copy(transferText=receiver!!.requestText) }
    }
    fun receiveTransfer(raw: String,activate: Boolean)=action {
        val r=receiver ?: throw LoginFailure("传输请求不存在")
        val c=r.offer(raw)
        if(c==null) mutable.update { it.copy(notice=r.progress) } else store(c,activate)
    }
}
data class UiState(val pendingImport: String="",val pendingImportPlatform: String="android_hd",val loaded: Boolean=false,val busy: Boolean=false,val error: String="",val notice: String="",val saved: Boolean=false,
    val qrUrl: String="",val qrStatus: String="",val captcha: CaptchaNeeded?=null,val smsSent: Boolean=false,val riskPhone: String="",val transferText: String="")

// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.authorization

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import io.github.iqonli.abiliauth.scanner.ScanContract
import android.graphics.BitmapFactory
import io.github.iqonli.abiliauth.AuthApplication
import io.github.iqonli.abiliauth.data.CredentialSelection
import io.github.iqonli.abiliauth.network.cookieHeader
import io.github.iqonli.abiliauth.ui.AuthTheme
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.*

class QrAuthorizationActivity: ComponentActivity() {
    private val repo get()=(application as AuthApplication).accounts
    private var selectedMid by mutableStateOf<Long?>(null)
    private var credentialId by mutableStateOf("")
    private var message by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var prepared by mutableStateOf<PreparedQrAuthorization?>(null)
    private var service: OfficialQrAuthorizationService?=null
    private var lastQr=""
    private val scanner=registerForActivityResult(ScanContract()) {r ->r.contents?.let {prepare(it)}}
    private val image=registerForActivityResult(ActivityResultContracts.GetContent()) {uri ->if(uri!=null) launchOperation {
        val options=BitmapFactory.Options().apply {inJustDecodeBounds=true}
        contentResolver.openInputStream(uri)!!.use {BitmapFactory.decodeStream(it,null,options)}
        options.inSampleSize=(maxOf(options.outWidth,options.outHeight)/1600).coerceAtLeast(1);options.inJustDecodeBounds=false
        val bitmap=contentResolver.openInputStream(uri)!!.use {BitmapFactory.decodeStream(it,null,options)} ?: error("图片无效")
        try {
            val raw=io.github.iqonli.abiliauth.scanner.BinaryEyeDecoder.decodeBitmap(bitmap)
            prepareInternal(raw)
        } finally {bitmap.recycle()}
    }}
    private fun launchOperation(block: suspend ()->Unit) {
        if(busy) return
        busy=true;message=""
        lifecycleScope.launch {
            try {withContext(Dispatchers.IO) {block()}}
            catch(e: CancellationException) {throw e}
            catch(e: Exception) {message=when(e) {is QrAuthorizationException,is IllegalArgumentException ->e.message ?: "授权失败";else ->"授权失败"};prepared=null}
            finally {busy=false}
        }
    }
    private fun prepare(raw: String)=launchOperation {prepareInternal(raw)}
    private suspend fun prepareInternal(raw: String) {
        prepared=null
        lastQr=raw
        val qr=parseBilibiliLoginQr(raw) ?: throw IllegalArgumentException("不是 B 站登录二维码")
        val mid=selectedMid ?: throw IllegalArgumentException("请选择账号")
        val id=credentialId
        val original=repo.state.value.accounts.single {it.mid==mid}
        val revision=original.revision
        val bound=OfficialQrAuthorizationService(PassportApi()) {
            val account=repo.state.value.accounts.singleOrNull {it.mid==mid && it.revision==revision} ?: throw QrAuthorizationException("账号或凭据已变化")
            val app=account.appCredentials.singleOrNull {it.credentialId==id} ?: throw QrAuthorizationException("请选择 APP 凭据")
            val cookie=cookieHeader(account.cookies,"https://passport.bilibili.com/".toHttpUrl()).split(';').mapNotNull {
                val pair=it.trim().split('=',limit=2);if(pair.size==2) pair[0] to pair[1] else null
            }.toMap()
            QrAuthorizationSession(cookie["SESSDATA"].orEmpty(),cookie["bili_jct"].orEmpty(),mid,
                cookie["buvid3"].orEmpty().ifBlank {app.buvid},app.accessToken,app.platform)
        }
        val result=bound.prepare(qr)
        service=bound;prepared=result
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedMid=intent.getLongExtra("mid",0).takeIf {it>0}
        setContent {AuthTheme {
            val state by repo.state.collectAsState()
            var raw by remember {mutableStateOf("")}
            var accountMenu by remember {mutableStateOf(false)}
            LaunchedEffect(state.accounts,selectedMid) {
                if(selectedMid==null) selectedMid=state.activeMid ?:state.accounts.firstOrNull()?.mid
                val account=state.accounts.find {it.mid==selectedMid}
                if(account!=null && account.appCredentials.none {it.credentialId==credentialId}) credentialId=CredentialSelection.choose(account)?.credentialId.orEmpty()
            }
            LaunchedEffect(Unit) {launchOperation {repo.load()}}
            Scaffold(modifier=Modifier.systemBarsPadding().imePadding(),topBar={TopAppBar(backgroundColor=MaterialTheme.colors.surface,contentColor=MaterialTheme.colors.onSurface,elevation=0.dp,title={Text("扫码授权")},navigationIcon={IconButton(onClick={finish()}){Icon(Icons.Default.ArrowBack,"返回")}})}) {padding ->
                Column(Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(message.isNotEmpty()) Text(message)
                    Text("为其他设备登录",style=MaterialTheme.typography.h5)
                    val account=state.accounts.find {it.mid==selectedMid}
                    Box {
                        OutlinedButton(onClick={accountMenu=true},enabled=!busy,modifier=Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) {Text(account?.displayName ?: "选择账号");account?.let {Text("UID ${it.mid}",style=MaterialTheme.typography.caption)}}
                            Icon(Icons.Default.ArrowDropDown,null)
                        }
                        DropdownMenu(accountMenu,{accountMenu=false}) {state.accounts.forEach {a ->DropdownMenuItem(onClick={selectedMid=a.mid;credentialId="";prepared=null;accountMenu=false}){Text("${a.displayName} UID ${a.mid}")}}}
                    }
                    Text("授权凭据",style=MaterialTheme.typography.subtitle1)
                    account?.appCredentials?.forEachIndexed {index,c ->Row {
                        RadioButton(credentialId==c.credentialId,{if(!busy){credentialId=c.credentialId;prepared=null}})
                        Text("${c.alias.ifBlank {c.platform+" 凭据 "+(index+1)}}${if(account.defaultAppCredentialId==c.credentialId) "（默认）" else ""}")
                    }}
                    if(account!=null && account.appCredentials.isEmpty()) Text("缺少 APP 凭据")
                    Button(onClick={scanner.launch(Unit)},modifier=Modifier.fillMaxWidth().height(48.dp),enabled=!busy && credentialId.isNotEmpty()){Text("扫描二维码")}
                    OutlinedButton(onClick={image.launch("image/*")},modifier=Modifier.fillMaxWidth(),enabled=!busy && credentialId.isNotEmpty()){Text("从图片识别")}
                    OutlinedTextField(raw,{raw=it},label={Text("二维码内容")},modifier=Modifier.fillMaxWidth())
                    TextButton(onClick={prepare(raw)},enabled=!busy && credentialId.isNotEmpty() && raw.isNotBlank()){Text("读取授权请求")}
                    if(lastQr.isNotBlank() && prepared==null && !busy) TextButton(onClick={prepare(lastQr)},enabled=credentialId.isNotBlank()){Text("使用所选凭据重试")}
                    prepared?.let {p ->
                        Text("${p.accountName} UID ${p.mid}",style=MaterialTheme.typography.h6)
                        Text("授权 ${p.qr.type.localizedLabel()} 登录")
                        p.location?.let {Text(it)}
                        Button(onClick={launchOperation {service!!.confirm(p);prepared=null;message="授权成功"}},enabled=!busy){Text("确认授权")}
                        TextButton(onClick={prepared=null},enabled=!busy){Text("取消")}
                    }
                }
            }
        }}
    }
}

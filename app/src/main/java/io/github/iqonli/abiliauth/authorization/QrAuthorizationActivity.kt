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
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import android.graphics.BitmapFactory
import io.github.iqonli.abiliauth.AuthApplication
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
    private val scanner=registerForActivityResult(ScanContract()) {r ->r.contents?.let {prepare(it)}}
    private val image=registerForActivityResult(ActivityResultContracts.GetContent()) {uri ->if(uri!=null) launchOperation {
        val options=BitmapFactory.Options().apply {inJustDecodeBounds=true}
        contentResolver.openInputStream(uri)!!.use {BitmapFactory.decodeStream(it,null,options)}
        options.inSampleSize=(maxOf(options.outWidth,options.outHeight)/1600).coerceAtLeast(1);options.inJustDecodeBounds=false
        val bitmap=contentResolver.openInputStream(uri)!!.use {BitmapFactory.decodeStream(it,null,options)} ?: error("图片无效")
        try {
            val pixels=IntArray(bitmap.width*bitmap.height);bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
            val raw=MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(bitmap.width,bitmap.height,pixels)))).text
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
                app.buvid.ifBlank {cookie["buvid3"].orEmpty()},app.accessToken,app.platform)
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
            LaunchedEffect(Unit) {launchOperation {repo.load()}}
            Scaffold(modifier=Modifier.systemBarsPadding().imePadding(),topBar={TopAppBar(title={Text("扫码授权")},navigationIcon={TextButton(onClick={finish()}){Text("返回",color=MaterialTheme.colors.onPrimary)}})}) {padding ->
                Column(Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(message.isNotEmpty()) Text(message)
                    Text("授权账号",style=MaterialTheme.typography.h6)
                    state.accounts.forEach {a -> Row {
                        RadioButton(selectedMid==a.mid,{if(!busy){selectedMid=a.mid;credentialId="";prepared=null}})
                        Text("${a.displayName} UID ${a.mid}")
                    }}
                    val account=state.accounts.find {it.mid==selectedMid}
                    account?.appCredentials?.forEachIndexed {index,c ->Row {
                        RadioButton(credentialId==c.credentialId,{if(!busy){credentialId=c.credentialId;prepared=null}})
                        Text("${c.platform} 凭据 ${index+1}")
                    }}
                    if(account!=null && account.appCredentials.isEmpty()) Text("缺少 APP 凭据")
                    Button(onClick={scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("").setBeepEnabled(false).setOrientationLocked(false))},enabled=!busy && credentialId.isNotEmpty()){Text("扫描二维码")}
                    OutlinedButton(onClick={image.launch("image/*")},enabled=!busy && credentialId.isNotEmpty()){Text("从图片识别")}
                    OutlinedTextField(raw,{raw=it},label={Text("二维码内容")},modifier=Modifier.fillMaxWidth())
                    TextButton(onClick={prepare(raw)},enabled=!busy && credentialId.isNotEmpty() && raw.isNotBlank()){Text("读取授权请求")}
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

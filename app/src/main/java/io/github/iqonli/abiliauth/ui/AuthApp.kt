// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui

import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import io.github.iqonli.abiliauth.data.BiliAccount

private val modes=listOf("tv" to "TV 扫码","hd" to "HD 扫码","web" to "WEB 扫码","password" to "账号密码","sms" to "短信验证码","browser" to "网页登录","cookie" to "Cookie / JSON","app" to "APP 凭据","transfer" to "BiliPai 迁移")

@Composable
fun AuthApp(vm: AuthViewModel,browser: (Boolean)->Unit,importFile: (Boolean,String)->Unit,scan: (Boolean)->Unit,image: (Boolean)->Unit) {
    val context=LocalContext.current
    val state by vm.accounts.collectAsState()
    val ui by vm.ui.collectAsState()
    var page by rememberSaveable { mutableStateOf("accounts") }
    var selectedMid by rememberSaveable { mutableStateOf<Long?>(null) }
    var mode by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var activate by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<BiliAccount?>(null) }
    var editing by remember { mutableStateOf<BiliAccount?>(null) }
    val snackbar=remember { SnackbarHostState() }
    SideEffect { vm.activateQr=activate }
    fun back() { if(page=="login") vm.resetLogin();mode="";page="accounts";selectedMid=null }
    BackHandler(enabled=page!="accounts") { back() }
    LaunchedEffect(ui.notice,ui.saved) {
        if(ui.saved) { mode="";page="accounts";selectedMid=null }
        if(ui.notice.isNotBlank()) snackbar.showSnackbar(ui.notice)
    }
    Scaffold(
        modifier=Modifier.fillMaxSize().systemBarsPadding().imePadding(),
        snackbarHost={ SnackbarHost(snackbar) },
        topBar={TopAppBar(title={ Text(when(page) { "login" -> modes.find { it.first==mode }?.second ?: "添加账号";"detail" -> "账号详情";else -> "aBiliAuth" }) },navigationIcon=if(page!="accounts") {{IconButton(onClick={back()}) {Icon(Icons.Default.ArrowBack,contentDescription="返回")}}} else null,
            actions={if(page=="accounts") TextButton(onClick={context.startActivity(Intent(context,io.github.iqonli.abiliauth.authorization.QrAuthorizationActivity::class.java))}) {Text("扫码",color=MaterialTheme.colors.onPrimary)};if(page=="accounts") TextButton(onClick={context.startActivity(Intent(context,AccountDataActivity::class.java))}) {Text("账号数据",color=MaterialTheme.colors.onPrimary)};if(page=="accounts") IconButton(onClick={page="about"}) {Icon(Icons.Default.Info,contentDescription="关于")}})},
        floatingActionButton={if(page=="accounts" && ui.loaded) FloatingActionButton(onClick={ vm.resetLogin();activate=false;page="login" }) {Icon(Icons.Default.Add,contentDescription="添加账号")}}
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if(ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(ui.error.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(ui.error,color=MaterialTheme.colors.error,modifier=Modifier.weight(1f))
                TextButton(onClick={vm.clearMessage()}){Text("关闭")}
            }
            if(!ui.loaded) {
                Column(Modifier.padding(24.dp)) {Text("正在读取账号");if(!ui.busy) Button(onClick={vm.load()}){Text("重试")}}
            } else when(page) {
                "accounts" -> {
                    OutlinedTextField(query,{query=it},label={Text("搜索账号或 UID")},singleLine=true,modifier=Modifier.fillMaxWidth().padding(16.dp))
                    val filtered=state.accounts.filter { query.isBlank() || it.displayName.contains(query,true) || it.name.contains(query,true) || it.mid.toString().contains(query) || it.note.contains(query,true) }
                    if(filtered.isEmpty()) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {Text(if(state.accounts.isEmpty()) "暂无账号" else "无匹配账号")}
                    LazyColumn(contentPadding=PaddingValues(bottom=88.dp)) {
                        items(filtered,key={it.mid}) { account ->
                            Column(Modifier.fillMaxWidth().clickable {selectedMid=account.mid;page="detail"}.padding(horizontal=16.dp,vertical=12.dp)) {
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text(account.displayName,style=MaterialTheme.typography.subtitle1,modifier=Modifier.weight(1f))
                                    if(account.mid==state.activeMid) Text("当前账号",color=MaterialTheme.colors.primary,style=MaterialTheme.typography.caption)
                                }
                                Text("UID ${account.mid}",style=MaterialTheme.typography.body2)
                                Text("WEB ${account.webState}",style=MaterialTheme.typography.caption)
                                Text(if(account.appCredentials.isEmpty()) "APP 未添加" else "APP ${account.appCredentials.joinToString(", ") {it.platform}}",style=MaterialTheme.typography.caption)
                            };Divider()
                        }
                    }
                }
                "detail" -> {
                    val account=state.accounts.find { it.mid==selectedMid }
                    if(account==null) Text("账号不存在",modifier=Modifier.padding(16.dp)) else Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Text(account.displayName,style=MaterialTheme.typography.h5)
                        Text("UID ${account.mid}")
                        if(account.name.isNotBlank()) Text("昵称 ${account.name}")
                        if(account.note.isNotBlank()) Text(account.note)
                        Text("WEB ${account.webState}")
                        Text("Cookie ${account.cookies.size} 项")
                        Button(onClick={context.startActivity(Intent(context,AccountDataActivity::class.java).putExtra("mid",account.mid))}) {Text("管理凭据")}
                        account.appCredentials.forEach { Text("APP ${it.platform}") }
                        Text("来源 ${account.source}")
                        Button(onClick={vm.activate(account.mid)},enabled=!ui.busy && account.mid!=state.activeMid) {Text(if(account.mid==state.activeMid) "当前账号" else "设为当前账号")}
                        OutlinedButton(onClick={editing=account},enabled=!ui.busy) {Text("编辑备注")}
                        OutlinedButton(onClick={vm.resetLogin();page="login";mode="";activate=false},enabled=!ui.busy) {Text("补充登录")}
                        TextButton(onClick={deleting=account},enabled=!ui.busy) {Text("删除账号",color=MaterialTheme.colors.error)}
                    }
                }
                "login" -> {
                    if(mode.isBlank()) LazyColumn {items(modes) { (key,label) ->
                        Row(Modifier.fillMaxWidth().clickable {mode=key;vm.prepareLogin(key)}.padding(20.dp),verticalAlignment=Alignment.CenterVertically) {Text(label,Modifier.weight(1f));Icon(Icons.Default.ChevronRight,contentDescription=null)};Divider()
                    }} else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick={vm.resetLogin();mode=""}){Text("其他登录方式")}
                        Row(verticalAlignment=Alignment.CenterVertically) {Checkbox(activate,{activate=it},enabled=!ui.busy);Text("设为当前账号")}
                        if(ui.riskPhone.isNotEmpty()) RiskForm(vm,ui.riskPhone,ui.busy,activate) else when(mode) {
                            "tv","hd","web" -> {
                                if(ui.qrUrl.isNotBlank()) QrImage(ui.qrUrl)
                                Text(ui.qrStatus)
                                Button(onClick={vm.resetLogin();vm.qr(mode,activate)},enabled=!ui.busy){Text("刷新二维码")}
                            }
                            "password" -> PasswordForm(vm,ui.busy,activate)
                            "sms" -> SmsForm(vm,ui.busy,ui.smsSent,activate)
                            "browser" -> Button(onClick={browser(activate)},enabled=!ui.busy){Text("打开网页登录")}
                            "cookie" -> ImportForm(vm,ui.busy,activate,importFile)
                            "app" -> AppForm(vm,ui.busy,activate)
                            "transfer" -> {
                                if(ui.transferText.isNotBlank()) QrImage(ui.transferText)
                                Text("使用 BiliPai 扫描接收码")
                                Button(onClick={scan(activate)},enabled=!ui.busy && ui.transferText.isNotBlank()){Text("扫描传输码")}
                                OutlinedButton(onClick={image(activate)},enabled=!ui.busy && ui.transferText.isNotBlank()){Text("从图片识别")}
                                var raw by remember {mutableStateOf("")}
                                Field(raw,{raw=it},"传输内容",singleLine=false)
                                OutlinedButton(onClick={vm.receiveTransfer(raw,activate)},enabled=!ui.busy && raw.isNotBlank()){Text("接收")}
                                TextButton(onClick={vm.beginTransfer()},enabled=!ui.busy){Text("重新生成接收码")}
                            }
                        }
                    }
                }
                "about" -> Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text("aBiliAuth 0.3.0",style=MaterialTheme.typography.h5)
                    Text("GPL-3.0-only")
                    Text("基于 BiliPai 登录实现，参考 PiliPlus 账号管理。")
                    Text("github.com/iqonli/aBiliAuth")
                }
            }
        }
    }
    deleting?.let { a -> AlertDialog(onDismissRequest={deleting=null},title={Text("删除账号")},text={Text("${a.displayName} UID ${a.mid}")},confirmButton={TextButton(onClick={vm.remove(a.mid);deleting=null;back()}){Text("删除")}},dismissButton={TextButton(onClick={deleting=null}){Text("取消")}}) }
    editing?.let { a ->
        var alias by remember(a.mid) {mutableStateOf(a.alias)};var note by remember(a.mid){mutableStateOf(a.note)}
        AlertDialog(onDismissRequest={editing=null},title={Text("编辑备注")},text={Column {Field(alias,{alias=it},"备注名称");Field(note,{note=it},"说明",singleLine=false)}},confirmButton={TextButton(onClick={vm.rename(a.mid,alias,note);editing=null}){Text("保存")}},dismissButton={TextButton(onClick={editing=null}){Text("取消")}})
    }
}
@Composable private fun Field(value: String,change: (String)->Unit,label: String,secret: Boolean=false,singleLine: Boolean=true) {
    var reveal by remember {mutableStateOf(false)}
    OutlinedTextField(value,change,label={Text(label)},singleLine=singleLine,modifier=Modifier.fillMaxWidth(),
        visualTransformation=if(secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions=KeyboardOptions(keyboardType=if(secret) KeyboardType.Password else KeyboardType.Text),
        trailingIcon=if(secret) {{IconButton(onClick={reveal=!reveal}){Icon(if(reveal) Icons.Default.VisibilityOff else Icons.Default.Visibility,contentDescription=if(reveal) "隐藏" else "显示")}}} else null)
}
@Composable private fun PasswordForm(vm: AuthViewModel,busy: Boolean,activate: Boolean) {
    var user by rememberSaveable {mutableStateOf("")};var password by remember {mutableStateOf("")}
    Field(user,{user=it},"账号");Field(password,{password=it},"密码",secret=true)
    Button(onClick={vm.password(user,password,activate)},enabled=!busy){Text("登录")}
}
@Composable private fun SmsForm(vm: AuthViewModel,busy: Boolean,sent: Boolean,activate: Boolean) {
    var phone by rememberSaveable {mutableStateOf("")};var cid by rememberSaveable {mutableStateOf("86")};var code by remember {mutableStateOf("")}
    Field(cid,{cid=it},"国家或地区区号");Field(phone,{phone=it},"手机号")
    OutlinedButton(onClick={vm.sendSms(phone,cid)},enabled=!busy){Text(if(sent) "重新发送" else "获取验证码")}
    Field(code,{code=it},"验证码")
    Button(onClick={vm.sms(code,activate)},enabled=!busy && sent){Text("登录")}
}
@Composable private fun RiskForm(vm: AuthViewModel,phone: String,busy: Boolean,activate: Boolean) {
    var code by remember {mutableStateOf("")};Text(phone)
    OutlinedButton(onClick={vm.sendRisk()},enabled=!busy){Text("获取验证码")}
    Field(code,{code=it},"验证码")
    Button(onClick={vm.verifyRisk(code,activate)},enabled=!busy){Text("验证")}
}
@Composable private fun ImportForm(vm: AuthViewModel,busy: Boolean,activate: Boolean,importFile: (Boolean,String)->Unit) {
    var raw by remember {mutableStateOf("")};var platform by rememberSaveable {mutableStateOf("android_hd")}
    Field(raw,{raw=it},"Cookie 或 JSON",singleLine=false)
    PlatformSelector(platform){platform=it}
    Button(onClick={vm.importText(raw,activate,platform)},enabled=!busy && raw.isNotBlank()){Text("导入")}
    OutlinedButton(onClick={importFile(activate,platform)},enabled=!busy){Text("选择文件")}
}
@Composable private fun AppForm(vm: AuthViewModel,busy: Boolean,activate: Boolean) {
    var mid by remember {mutableStateOf("")};var token by remember {mutableStateOf("")};var refresh by remember {mutableStateOf("")};var platform by rememberSaveable {mutableStateOf("android_hd")}
    Field(mid,{mid=it},"UID（可留空）");PlatformSelector(platform){platform=it}
    Field(token,{token=it},"access_token",secret=true);Field(refresh,{refresh=it},"refresh_token",secret=true)
    Button(onClick={vm.manualApp(mid,token,refresh,platform,activate)},enabled=!busy && token.isNotBlank()){Text("验证并保存")}
}
@Composable private fun PlatformSelector(value: String,change: (String)->Unit) {
    var expanded by remember {mutableStateOf(false)}
    Box {OutlinedButton(onClick={expanded=true}){Text("Token 平台 $value")};DropdownMenu(expanded,{expanded=false}) {listOf("android_hd","tv","android","android64").forEach { p -> DropdownMenuItem(onClick={change(p);expanded=false}){Text(p)} }}}
}
@Composable private fun QrImage(text: String) {
    val bitmap=remember(text) {runCatching {
        val bits=QRCodeWriter().encode(text,BarcodeFormat.QR_CODE,640,640)
        Bitmap.createBitmap(640,640,Bitmap.Config.RGB_565).apply {setPixels(IntArray(640*640){ i -> if(bits[i%640,i/640]) android.graphics.Color.BLACK else android.graphics.Color.WHITE },0,640,0,0,640,640)}
    }.getOrNull()}
    if(bitmap!=null) Image(bitmap.asImageBitmap(),contentDescription="登录二维码",modifier=Modifier.fillMaxWidth().heightIn(max=320.dp).aspectRatio(1f)) else Text("二维码生成失败")
}

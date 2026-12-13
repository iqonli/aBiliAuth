// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui

import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import androidx.compose.ui.draw.clip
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
private enum class RootRoute { ACCOUNTS, LOGIN, SETTINGS }
@Composable
fun AuthApp(vm: AuthViewModel,browser: (Boolean)->Unit,importFile: (Boolean,String)->Unit,scan: (Boolean)->Unit,image: (Boolean)->Unit) {
    val context=LocalContext.current
    val state by vm.accounts.collectAsState();val ui by vm.ui.collectAsState()
    var route by rememberSaveable {mutableStateOf(RootRoute.ACCOUNTS)}
    var mode by rememberSaveable {mutableStateOf("")};var query by rememberSaveable {mutableStateOf("")}
    var activate by rememberSaveable {mutableStateOf(false)};var sorting by rememberSaveable {mutableStateOf("自定义")}
    var sortMenu by remember {mutableStateOf(false)};var editing by remember {mutableStateOf<BiliAccount?>(null)}
    var deleting by remember {mutableStateOf<BiliAccount?>(null)}
    val snackbar=remember {SnackbarHostState()}
    SideEffect {vm.activateQr=activate}
    fun back() {if(route==RootRoute.LOGIN) vm.resetLogin();route=RootRoute.ACCOUNTS;mode=""}
    BackHandler(route!=RootRoute.ACCOUNTS){back()}
    LaunchedEffect(ui.saved,ui.notice) {if(ui.saved){route=RootRoute.ACCOUNTS;mode=""};if(ui.notice.isNotBlank()) snackbar.showSnackbar(ui.notice)}
    fun openData(mid: Long?=null) {context.startActivity(Intent(context,AccountDataActivity::class.java).apply {mid?.let {putExtra("mid",it)}})}
    Scaffold(modifier=Modifier.systemBarsPadding().imePadding(),backgroundColor=MaterialTheme.colors.background,
        snackbarHost={SnackbarHost(snackbar)},
        topBar={TopAppBar(backgroundColor=MaterialTheme.colors.surface,contentColor=MaterialTheme.colors.onSurface,elevation=0.dp,
            title={Text(when(route){RootRoute.ACCOUNTS -> "aBiliAuth";RootRoute.SETTINGS -> "设置";RootRoute.LOGIN -> modes.find {it.first==mode}?.second ?: "添加账号"})},
            navigationIcon=if(route!=RootRoute.ACCOUNTS) {{IconButton(onClick={back()}){Icon(Icons.Default.ArrowBack,"返回")}}} else null,
            actions={if(route==RootRoute.ACCOUNTS) IconButton(onClick={route=RootRoute.SETTINGS}){Icon(Icons.Default.Settings,"设置")}})},
        bottomBar={if(route==RootRoute.ACCOUNTS) BottomNavigation(backgroundColor=MaterialTheme.colors.surface,elevation=4.dp) {
            BottomNavigationItem(true,{},icon={Icon(Icons.Default.AccountCircle,"账号")},label={Text("账号")})
            BottomNavigationItem(false,{context.startActivity(Intent(context,io.github.iqonli.abiliauth.authorization.QrAuthorizationActivity::class.java))},icon={Icon(Icons.Default.CropFree,"扫码")},label={Text("扫码")})
            BottomNavigationItem(false,{openData()},icon={Icon(Icons.Default.Folder,"数据")},label={Text("数据")})
        }},floatingActionButton={if(route==RootRoute.ACCOUNTS && ui.loaded) ExtendedFloatingActionButton(text={Text("添加账号")},icon={Icon(Icons.Default.Add,null)},onClick={vm.resetLogin();activate=false;mode="";route=RootRoute.LOGIN})}
    ) {padding ->Column(Modifier.fillMaxSize().padding(padding)) {
        if(ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(ui.error.isNotBlank()) Surface(color=MaterialTheme.colors.error.copy(alpha=.08f),modifier=Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=8.dp)) {
            Row(Modifier.padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {Text(ui.error,Modifier.weight(1f),color=MaterialTheme.colors.error);TextButton(onClick={vm.clearMessage()}){Text("关闭")}}
        }
        if(!ui.loaded) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {if(ui.busy) CircularProgressIndicator() else OutlinedButton(onClick={vm.load()}){Text("重新读取账号")}}
        else when(route) {
            RootRoute.ACCOUNTS -> {
                Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {Text("账号",style=MaterialTheme.typography.h5);Text("${state.accounts.size} 个已保存",style=MaterialTheme.typography.caption,color=MaterialTheme.colors.onSurface.copy(alpha=.6f))}
                    Box {IconButton(onClick={sortMenu=true}){Icon(Icons.Default.Sort,"排序")};DropdownMenu(sortMenu,{sortMenu=false}) {
                        listOf("自定义","最近使用","添加时间","昵称","UID").forEach {v ->DropdownMenuItem(onClick={sorting=v;sortMenu=false}){Text(v)}}
                    }}
                }
                OutlinedTextField(query,{query=it},singleLine=true,placeholder={Text("搜索昵称、备注或 UID")},leadingIcon={Icon(Icons.Default.Search,null)},modifier=Modifier.fillMaxWidth().padding(horizontal=20.dp))
                val filtered=state.accounts.filter {query.isBlank() || it.displayName.contains(query,true) || it.name.contains(query,true) || it.note.contains(query,true) || it.mid.toString().contains(query)}
                val accounts=when(sorting){"最近使用" ->filtered.sortedByDescending {it.lastUsedAt};"添加时间" ->filtered.sortedByDescending {it.createdAt};"昵称" ->filtered.sortedBy {it.displayName};"UID" ->filtered.sortedBy {it.mid};else ->filtered.sortedBy {it.sortOrder}}
                if(accounts.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally) {Icon(Icons.Default.AccountCircle,null,Modifier.size(56.dp),tint=MaterialTheme.colors.primary.copy(alpha=.35f));Spacer(Modifier.height(16.dp));Text(if(state.accounts.isEmpty()) "尚未添加账号" else "没有匹配的账号")}}
                LazyColumn(contentPadding=PaddingValues(start=20.dp,end=20.dp,top=16.dp,bottom=96.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    items(accounts,key={it.mid}) {a ->
                        var menu by remember {mutableStateOf(false)}
                        Card(elevation=1.dp,modifier=Modifier.fillMaxWidth().clickable {openData(a.mid)}) {
                            Column(Modifier.padding(16.dp)) {
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colors.primary.copy(alpha=.1f)),contentAlignment=Alignment.Center) {
                                        if(a.face.isNotBlank()) AsyncImage(a.face,a.displayName,modifier=Modifier.fillMaxSize()) else Text(a.displayName.take(1),style=MaterialTheme.typography.h6,color=MaterialTheme.colors.primary)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {Text(a.displayName,style=MaterialTheme.typography.subtitle1);Text("UID ${a.mid}",style=MaterialTheme.typography.caption,color=MaterialTheme.colors.onSurface.copy(alpha=.65f))}
                                    Box {IconButton(onClick={menu=true},modifier=Modifier.size(32.dp)){Icon(Icons.Default.MoreVert,"更多")};DropdownMenu(menu,{menu=false}) {
                                        DropdownMenuItem(onClick={vm.activate(a.mid);menu=false}){Text("设为当前账号")}
                                        DropdownMenuItem(onClick={editing=a;menu=false}){Text("编辑备注")}
                                        DropdownMenuItem(onClick={openData(a.mid);menu=false}){Text("管理凭据")}
                                        DropdownMenuItem(onClick={deleting=a;menu=false}){Text("删除账号",color=MaterialTheme.colors.error)}
                                    }}
                                }
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    AccountBadge("WEB ${a.webState}")
                                    AccountBadge("APP ${a.appCredentials.size} 组")
                                    if(a.mid==state.activeMid) AccountBadge("当前账号",true)
                                }
                                if(a.note.isNotBlank()){Spacer(Modifier.height(10.dp));Text(a.note,style=MaterialTheme.typography.body2,maxLines=2,color=MaterialTheme.colors.onSurface.copy(alpha=.65f))}
                            }
                        }
                    }
                }
            }
            RootRoute.LOGIN -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                if(mode.isBlank()) {
                    Text("选择登录方式",style=MaterialTheme.typography.h5)
                    modes.chunked(2).forEach {pair ->Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {pair.forEach {(key,label) ->
                        Card(elevation=1.dp,modifier=Modifier.weight(1f).clickable {mode=key;vm.prepareLogin(key)}) {Column(Modifier.padding(18.dp)) {Icon(if(key in listOf("tv","hd","web")) Icons.Default.CropFree else if(key=="browser") Icons.Default.Language else Icons.Default.VpnKey,null,tint=MaterialTheme.colors.primary);Spacer(Modifier.height(12.dp));Text(label)}}
                    };if(pair.size==1) Spacer(Modifier.weight(1f))}}
                } else {
                    TextButton(onClick={vm.resetLogin();mode=""}){Text("其他登录方式")}
                    if(ui.riskPhone.isNotBlank()) RiskForm(vm,ui.riskPhone,ui.busy,activate) else Card(elevation=0.dp) {Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        when(mode) {
                            "tv","hd","web" ->{if(ui.qrUrl.isNotBlank()) QrImage(ui.qrUrl);Text(ui.qrStatus);OutlinedButton(onClick={vm.resetLogin();vm.qr(mode,activate)},enabled=!ui.busy){Text("刷新二维码")}}
                            "password" ->PasswordForm(vm,ui.busy,activate)
                            "sms" ->SmsForm(vm,ui.busy,ui.smsSent,activate)
                            "browser" ->Button(onClick={browser(activate)},enabled=!ui.busy,modifier=Modifier.fillMaxWidth()){Text("打开网页登录")}
                            "cookie" ->ImportForm(vm,ui.busy,activate,importFile)
                            "app" ->AppForm(vm,ui.busy,activate)
                            "transfer" ->{if(ui.transferText.isNotBlank()) QrImage(ui.transferText);Text("使用 BiliPai 扫描接收码");Button(onClick={scan(activate)},enabled=!ui.busy){Text("扫描传输码")};OutlinedButton(onClick={image(activate)},enabled=!ui.busy){Text("从图片识别")};var raw by remember {mutableStateOf("")};Field(raw,{raw=it},"传输内容",singleLine=false);TextButton(onClick={vm.receiveTransfer(raw,activate)},enabled=!ui.busy && raw.isNotBlank()){Text("接收")};TextButton(onClick={vm.beginTransfer()},enabled=!ui.busy){Text("重新生成接收码")}}
                        }
                    }}
                    Row(verticalAlignment=Alignment.CenterVertically) {Checkbox(activate,{activate=it},enabled=!ui.busy);Text("设为当前账号")}
                }
            }
            RootRoute.SETTINGS ->Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                Text("aBiliAuth ${io.github.iqonli.abiliauth.BuildConfig.VERSION_NAME}",style=MaterialTheme.typography.h5)
                Card {Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text("Kotlin 与 Material Design 2")
                    Text("本地明文凭据存储")
                    TextButton(onClick={openData()}){Text("备份与恢复")}
                }}
                Text("开源来源",style=MaterialTheme.typography.h6)
                listOf("BiliPai" to "https://github.com/jay3-yy/BiliPai","PiliPlus" to "https://github.com/bggRGjQaUbCoE/PiliPlus","Binary Eye" to "https://github.com/markusfisch/BinaryEye").forEach {(title,url) ->OutlinedButton(onClick={context.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)))},modifier=Modifier.fillMaxWidth()){Text(title)}}
                Text("GPL-3.0-only",style=MaterialTheme.typography.caption)
            }
        }
    }}
    deleting?.let {a ->AlertDialog(onDismissRequest={deleting=null},title={Text("删除账号")},text={Text("${a.displayName} UID ${a.mid}")},confirmButton={TextButton(onClick={vm.remove(a.mid);deleting=null}){Text("删除")}},dismissButton={TextButton(onClick={deleting=null}){Text("取消")}})}
    editing?.let {a ->var alias by remember(a.mid){mutableStateOf(a.alias)};var note by remember(a.mid){mutableStateOf(a.note)}
        AlertDialog(onDismissRequest={editing=null},title={Text("编辑备注")},text={Column {Field(alias,{alias=it},"备注名称");Field(note,{note=it},"说明",singleLine=false)}},confirmButton={TextButton(onClick={vm.rename(a.mid,alias,note);editing=null}){Text("保存")}},dismissButton={TextButton(onClick={editing=null}){Text("取消")}})
    }
}
@Composable private fun AccountBadge(text: String,highlight: Boolean=false) {
    Surface(color=MaterialTheme.colors.primary.copy(alpha=if(highlight) .14f else .05f),shape=RoundedCornerShape(4.dp)) {Text(text,style=MaterialTheme.typography.caption,color=if(highlight) MaterialTheme.colors.primary else MaterialTheme.colors.onSurface.copy(alpha=.7f),modifier=Modifier.padding(horizontal=8.dp,vertical=4.dp))}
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
    TextButton(onClick={vm.saveUnverified(raw,platform,activate)},enabled=!busy && raw.isNotBlank()){Text("保存为未验证")}
}
@Composable private fun AppForm(vm: AuthViewModel,busy: Boolean,activate: Boolean) {
    var mid by remember {mutableStateOf("")};var token by remember {mutableStateOf("")};var refresh by remember {mutableStateOf("")};var platform by rememberSaveable {mutableStateOf("android_hd")}
    Field(mid,{mid=it},"UID（可留空）");PlatformSelector(platform){platform=it}
    Field(token,{token=it},"access_token",secret=true);Field(refresh,{refresh=it},"refresh_token",secret=true)
    Button(onClick={vm.manualApp(mid,token,refresh,platform,activate)},enabled=!busy && token.isNotBlank()){Text("验证并保存")}
    TextButton(onClick={vm.saveAppUnverified(mid,token,refresh,platform,activate)},enabled=!busy && token.isNotBlank()){Text("保存为未验证")}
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

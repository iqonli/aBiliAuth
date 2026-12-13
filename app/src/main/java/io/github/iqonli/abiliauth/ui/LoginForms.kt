// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui

import io.github.iqonli.abiliauth.login.CredentialImport
import io.github.iqonli.abiliauth.data.*
import kotlinx.serialization.json.*
import kotlinx.serialization.builtins.ListSerializer
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

@Composable internal fun Field(value: String,change: (String)->Unit,label: String,secret: Boolean=false,singleLine: Boolean=true) {
    var reveal by remember {mutableStateOf(false)}
    OutlinedTextField(value,change,label={Text(label)},singleLine=singleLine,modifier=Modifier.fillMaxWidth(),
        visualTransformation=if(secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions=KeyboardOptions(keyboardType=if(secret) KeyboardType.Password else KeyboardType.Text),
        trailingIcon=if(secret) {{IconButton(onClick={reveal=!reveal}){Icon(if(reveal) Icons.Default.VisibilityOff else Icons.Default.Visibility,contentDescription=if(reveal) "隐藏" else "显示")}}} else null)
}
@Composable internal fun PasswordForm(vm: AuthViewModel,busy: Boolean,activate: Boolean) {
    var user by rememberSaveable {mutableStateOf("")};var password by remember {mutableStateOf("")}
    Field(user,{user=it},"账号");Field(password,{password=it},"密码",secret=true)
    Button(onClick={vm.password(user,password,activate)},enabled=!busy){Text("登录")}
}
@Composable internal fun SmsForm(vm: AuthViewModel,busy: Boolean,sent: Boolean,activate: Boolean) {
    var phone by rememberSaveable {mutableStateOf("")};var cid by rememberSaveable {mutableStateOf("86")};var code by remember {mutableStateOf("")}
    Field(cid,{cid=it},"国家或地区区号");Field(phone,{phone=it},"手机号")
    OutlinedButton(onClick={vm.sendSms(phone,cid)},enabled=!busy){Text(if(sent) "重新发送" else "获取验证码")}
    Field(code,{code=it},"验证码")
    Button(onClick={vm.sms(code,activate)},enabled=!busy && sent){Text("登录")}
}
@Composable internal fun RiskForm(vm: AuthViewModel,phone: String,busy: Boolean,activate: Boolean) {
    var code by remember {mutableStateOf("")};Text(phone)
    OutlinedButton(onClick={vm.sendRisk()},enabled=!busy){Text("获取验证码")}
    Field(code,{code=it},"验证码")
    Button(onClick={vm.verifyRisk(code,activate)},enabled=!busy){Text("验证")}
}
@Composable internal fun ImportForm(vm: AuthViewModel,busy: Boolean,activate: Boolean,importFile: (Boolean,String)->Unit) {
    var raw by remember {mutableStateOf("")};var platform by rememberSaveable {mutableStateOf("android_hd")}
    Field(raw,{raw=it},"Cookie 或 JSON",singleLine=false)
    PlatformSelector(platform){platform=it}
    var review by remember {mutableStateOf<Boolean?>(null)}
    val importState by vm.ui.collectAsState()
    LaunchedEffect(importState.pendingImport) {
        if(importState.pendingImport.isNotEmpty()) {
            raw=importState.pendingImport;platform=importState.pendingImportPlatform
            vm.clearStagedImport();review=true
        }
    }
    Button(onClick={review=true},enabled=!busy && raw.isNotBlank()){Text("验证并导入")}
    OutlinedButton(onClick={importFile(activate,platform)},enabled=!busy){Text("选择文件")}
    TextButton(onClick={review=false},enabled=!busy && raw.isNotBlank()){Text("直接导入")}
    review?.let {verify ->
        val parsed=remember(raw) {runCatching {CredentialImport.entries(raw,"unknown")}}
        val entries=parsed.getOrNull().orEmpty()
        val choices=remember(raw) {entries.map {it.getOrNull()?.apps?.map {a ->a.platform.takeUnless {p ->p=="unknown"} ?: platform}.orEmpty()}.toMutableStateList()}
        val isBackup=remember(raw) {runCatching {(BackupCodec.json.parseToJsonElement(raw) as? JsonObject)?.get("format")?.jsonPrimitive?.content=="abiliauth-account-backup"}.getOrDefault(false)}
        AppDialog(onDismissRequest={review=null},title={Text(if(isBackup) "恢复备份" else "导入 ${entries.size} 个账号")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if(isBackup) Text("合并凭据，保留本地备注")
            else if(parsed.isFailure) Text("JSON 或 Cookie 格式错误")
            else entries.forEachIndexed {index,result ->
                val c=result.getOrNull()
                Text(c?.mid?.let {"UID $it"} ?: "第 ${index+1} 项")
                if(c==null) Text(result.exceptionOrNull()?.let {if(it is kotlinx.serialization.SerializationException) "凭据格式错误" else it.message} ?: "格式错误")
                else c.apps.forEachIndexed {appIndex,a ->PlatformSelector(choices[index][appIndex]) {selected ->choices[index]=choices[index].toMutableList().apply {set(appIndex,selected)}}}
            }
        }},confirmButton={TextButton(enabled=isBackup || entries.any {it.isSuccess},onClick={
            val normalized=if(isBackup) raw else buildJsonObject {put("accounts",JsonArray(entries.mapIndexed {index,result ->
                val c=result.getOrNull()
                if(c==null) buildJsonObject {put("name",JsonPrimitive("第 ${index+1} 项"))}
                else buildJsonObject {
                    c.mid?.let {put("mid",JsonPrimitive(it))};put("name",JsonPrimitive(c.name));put("face",JsonPrimitive(c.face));put("webRefreshToken",JsonPrimitive(c.webRefreshToken))
                    put("cookies",BackupCodec.json.encodeToJsonElement(ListSerializer(CookieRecord.serializer()),c.cookies))
                    put("appCredentials",BackupCodec.json.encodeToJsonElement(ListSerializer(AppCredential.serializer()),c.apps.mapIndexed {i,a ->a.copy(platform=choices[index][i])}))
                }
            }))}.toString()
            review=null
            if(verify) vm.importText(normalized,activate,platform) else vm.saveUnverified(normalized,platform,activate)
        }){Text(if(verify && !isBackup) "验证并导入" else "导入")}},dismissButton={TextButton(onClick={review=null}){Text("取消")}})
    }
}
@Composable internal fun AppForm(vm: AuthViewModel,busy: Boolean,activate: Boolean,suggestedMid: String) {
    var mid by remember {mutableStateOf(suggestedMid)};var token by remember {mutableStateOf("")};var refresh by remember {mutableStateOf("")};var platform by rememberSaveable {mutableStateOf("android_hd")}
    Field(mid,{mid=it},"UID（在线验证可留空）");PlatformSelector(platform){platform=it}
    Field(token,{token=it},"access_token",secret=true);Field(refresh,{refresh=it},"refresh_token",secret=true)
    Button(onClick={vm.manualApp(mid,token,refresh,platform,activate)},enabled=!busy && token.isNotBlank()){Text("验证并保存")}
    TextButton(onClick={vm.saveAppUnverified(mid,token,refresh,platform,activate)},enabled=!busy && token.isNotBlank() && (mid.toLongOrNull() ?: 0)>0){Text("保存为未验证")}
}
@Composable internal fun PlatformSelector(value: String,change: (String)->Unit) {
    var expanded by remember {mutableStateOf(false)}
    Box {OutlinedButton(onClick={expanded=true}){Text("Token 平台 $value")};DropdownMenu(expanded,{expanded=false}) {listOf("android_hd","tv","android","android64").forEach { p -> DropdownMenuItem(onClick={change(p);expanded=false}){Text(p)} }}}
}
@Composable internal fun QrImage(text: String) {
    val bitmap=remember(text) {runCatching {
        val bits=QRCodeWriter().encode(text,BarcodeFormat.QR_CODE,640,640)
        Bitmap.createBitmap(640,640,Bitmap.Config.RGB_565).apply {setPixels(IntArray(640*640){ i -> if(bits[i%640,i/640]) android.graphics.Color.BLACK else android.graphics.Color.WHITE },0,640,0,0,640,640)}
    }.getOrNull()}
    if(bitmap!=null) Image(bitmap.asImageBitmap(),contentDescription="登录二维码",modifier=Modifier.fillMaxWidth().heightIn(max=320.dp).aspectRatio(1f).background(androidx.compose.ui.graphics.Color.White)) else Text("二维码生成失败")
}

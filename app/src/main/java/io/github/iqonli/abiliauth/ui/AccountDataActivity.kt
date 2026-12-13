// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui

import android.content.*
import android.os.Bundle
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import kotlinx.serialization.json.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import io.github.iqonli.abiliauth.AuthApplication
import io.github.iqonli.abiliauth.data.*
import io.github.iqonli.abiliauth.login.validateCandidate
import io.github.iqonli.abiliauth.network.*
import kotlinx.coroutines.*
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File

class AccountDataActivity: ComponentActivity() {
    private val repo get()=(application as AuthApplication).accounts
    private var status by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var ready by mutableStateOf(false)
    private var pendingBackup by mutableStateOf<AccountBackup?>(null)
    private val exportState: ExportState by viewModels()
    private var pendingOutput: String
        get()=exportState.text
        set(value) {exportState.text=value}
    private val saveFile=registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {uri ->
        if(uri!=null) work {
            check(pendingOutput.isNotEmpty()) {"请重新导出"}
            contentResolver.openOutputStream(uri,"wt")!!.use {it.write(pendingOutput.toByteArray())}
            pendingOutput="";status="已保存"
        } else pendingOutput=""
    }
    private val openFile=registerForActivityResult(ActivityResultContracts.OpenDocument()) {uri ->
        if(uri!=null) work {
            val text=contentResolver.openInputStream(uri)!!.use {input ->
                val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
                while(true) {val n=input.read(buffer);if(n<0) break;require(out.size()+n<=8_000_000);out.write(buffer,0,n)}
                out.toString("UTF-8")
            }
            pendingBackup=BackupCodec.decode(text)
        }
    }
    private fun work(block: suspend ()->Unit) {
        if(busy) return
        busy=true;status=""
        lifecycleScope.launch {
            try {withContext(Dispatchers.IO) {block()}}
            catch(e: CancellationException) {throw e}
            catch(e: Exception) {status=when(e) {is StorageException -> "账号数据读取失败";is LoginFailure -> e.message ?: "验证失败";is IllegalArgumentException -> "数据格式错误";else -> "操作失败"}}
            finally {busy=false}
        }
    }
    private fun copy(text: String) {
        val clip=ClipData.newPlainText("aBiliAuth",text)
        clip.description.extras=PersistableBundle().apply {putBoolean("android.content.extra.IS_SENSITIVE",true)}
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip);status="已复制"
    }
    private fun share(text: String) = work {
        val dir=File(cacheDir,"exports").apply {mkdirs()}
        dir.listFiles()?.forEach {it.delete()}
        val file=File(dir,"aBiliAuth-${System.currentTimeMillis()}.json").apply {writeText(text)}
        val uri=FileProvider.getUriForFile(this@AccountDataActivity,packageName+".files",file)
        withContext(Dispatchers.Main) {startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type="application/json";putExtra(Intent.EXTRA_STREAM,uri);clipData=ClipData.newRawUri("aBiliAuth",uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        },"分享"))}
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {AuthTheme {
            val state by repo.state.collectAsState()
            var mid by remember {mutableStateOf(intent.getLongExtra("mid",0).takeIf {it>0})}
            var tab by remember {mutableStateOf(0)}
            var editor by remember {mutableStateOf<EditPayload?>(null)}
            var confirmDelete by remember {mutableStateOf(false)}
            var selected by remember {mutableStateOf(setOf<Long>())}
            var importText by remember {mutableStateOf<String?>(null)}
            LaunchedEffect(Unit) {work {repo.load();ready=true}}
            Scaffold(modifier=Modifier.systemBarsPadding().imePadding(),topBar={TopAppBar(backgroundColor=MaterialTheme.colors.surface,contentColor=MaterialTheme.colors.onSurface,elevation=0.dp,title={Text(if(mid==null) "账号数据" else "凭据管理")},navigationIcon={IconButton(onClick={if(mid!=null && !intent.hasExtra("mid")){mid=null}else finish()}) {Icon(Icons.Default.ArrowBack,"返回")}})}) {padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(status.isNotEmpty()) Text(status,modifier=Modifier.padding(16.dp),color=MaterialTheme.colors.primary)
                    if(ready) {
                        val a=state.accounts.find {it.mid==mid}
                        if(mid!=null && a==null) Text("账号不存在",modifier=Modifier.padding(16.dp))
                        else if(a!=null) {
                            ScrollableTabRow(tab) {listOf("概览","Cookie","APP 凭据","高级").forEachIndexed {i,title -> Tab(tab==i,{tab=i},text={Text(title)})}}
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                when(tab) {
                                    0 -> {
                                        Button(onClick={startActivity(Intent(this@AccountDataActivity,io.github.iqonli.abiliauth.authorization.QrAuthorizationActivity::class.java).putExtra("mid",a.mid))}) {Text("扫码授权")}
                                        Text(a.displayName,style=MaterialTheme.typography.h5);Text("UID ${a.mid}")
                                        Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {Text("WEB ${a.webState}");Text("APP ${a.appCredentials.size} 组")}
                                        if(a.note.isNotBlank()) Text(a.note,style=MaterialTheme.typography.body2)
                                        ExportButtons(BackupCodec.encode(state,a.mid))
                                        OutlinedButton(onClick={copy(BackupCodec.json.encodeToString(PublicAccount.serializer(),PublicAccount(a.mid,a.name,a.alias,a.face,a.note)))}) {Text("复制公开资料")}
                                    }
                                    1 -> {
                                        val cookieJson=BackupCodec.json.encodeToString(ListSerializer(CookieRecord.serializer()),a.cookies)
                                        Row {TextButton(onClick={copy(cookieHeader(a.cookies,"https://api.bilibili.com/".toHttpUrl()))}) {Text("复制 Header")};TextButton(onClick={copy(cookieJson)}) {Text("复制 JSON")}}
                                        ExportButtons(cookieJson)
                                        Row {TextButton(onClick={editor=EditPayload(a.mid,a.revision,"cookies",cookieJson)}) {Text("编辑全部")};TextButton(onClick={editor=EditPayload(a.mid,a.revision,"merge","")}) {Text("合并导入")}}
                                        Button(onClick={work {
                                            try {
                                                val validated=validateCandidate(LoginCandidate(a.cookies,mid=a.mid,source=a.source))
                                                repo.markWebState(a.mid,a.revision,validated.webState);status="验证通过"
                                            } catch(e: LoginFailure) {
                                                if(e.message=="登录已失效" || e.message?.contains("-101")==true) repo.markWebState(a.mid,a.revision,"已失效")
                                                throw e
                                            }
                                        }},enabled=!busy) {Text("验证 Cookie")}
                                        a.webSessions.forEachIndexed {i,session ->
                                            TextButton(onClick={work {repo.useWebSession(a.mid,a.revision,i);status="已切换 WEB 会话"}}) {Text("使用历史会话 ${i+1} ${session.source}")}
                                        }
                                        a.cookies.forEachIndexed {i,c ->
                                            SecretRow(c.name,"${c.domain}${c.path}",c.value,{copy(c.value)},
                                                edit={editor=EditPayload(a.mid,a.revision,"cookie:$i",BackupCodec.json.encodeToString(CookieRecord.serializer(),c))},
                                                delete={work {repo.editCredentials(a.mid,a.revision,cookies=a.cookies.filterIndexed {index,_ ->index!=i})}})
                                        }
                                        TextButton(onClick={editor=EditPayload(a.mid,a.revision,"newCookie",BackupCodec.json.encodeToString(CookieRecord.serializer(),CookieRecord("","")))}) {Text("新增 Cookie")}
                                    }
                                    2 -> {
                                        a.appCredentials.forEachIndexed {i,c ->
                                            Text(c.alias.ifBlank {c.platform},style=MaterialTheme.typography.h6)
                                            Row {
                                                TextButton(onClick={work {repo.credentialMetadata(a.mid,c.credentialId,setDefault=true)}}) {Text(if(a.defaultAppCredentialId==c.credentialId) "默认凭据" else "设为默认")}
                                                TextButton(onClick={editor=EditPayload(a.mid,a.revision,"alias:"+c.credentialId,c.alias)}) {Text("备注")}
                                            }
                                            SecretRow("access_token","",c.accessToken,{copy(c.accessToken)},
                                                edit={editor=EditPayload(a.mid,a.revision,"app:$i",BackupCodec.json.encodeToString(AppCredential.serializer(),c))},
                                                delete={work {repo.editCredentials(a.mid,a.revision,apps=a.appCredentials.filterIndexed {index,_ -> index!=i})}})
                                            SecretRow("refresh_token","",c.refreshToken,{copy(c.refreshToken)})
                                            Text("状态 ${c.state}")
                                            TextButton(onClick={work {validateAppCredential(c,a.mid);repo.markAppState(a.mid,a.revision,c.credentialId,"已验证");status="验证通过"}},enabled=!busy) {Text("验证凭据")}
                                        }
                                        TextButton(onClick={editor=EditPayload(a.mid,a.revision,"newApp",BackupCodec.json.encodeToString(AppCredential.serializer(),AppCredential("android_hd","")))}) {Text("新增 APP 凭据")}
                                    }
                                    3 -> {
                                        TextButton(onClick={work {repo.activate(a.mid);status="已设为当前账号"}},enabled=!busy){Text(if(state.activeMid==a.mid) "当前账号" else "设为当前账号")}
                                        listOf("RECOMMENDATION" to "推荐","WATCH_HISTORY" to "观看记录","PLAYBACK" to "视频取流").forEach {(key,title) ->
                                            Text(title)
                                            Text(state.purposes[key]?.let {id -> state.accounts.find {it.mid==id}?.displayName} ?: "跟随当前账号")
                                            Row {TextButton(onClick={work {repo.setPurpose(key,a.mid)}}){Text("使用此账号")};TextButton(onClick={work {repo.setPurpose(key,null)}}){Text("跟随当前账号")}}
                                        }
                                        Text("用途不影响其他应用。",style=MaterialTheme.typography.caption)
                                    }
                                }
                            }
                        } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                            Text("备份与恢复",style=MaterialTheme.typography.h5)
                            if(state.accounts.isNotEmpty()) {
                                Button(onClick={pendingOutput=BackupCodec.encode(state);saveFile.launch("aBiliAuth-all-credentials-${System.currentTimeMillis()}.json")},enabled=!busy) {Text("导出所有凭据")}
                                ExportButtons(BackupCodec.encode(state))
                            }
                            Row {OutlinedButton(onClick={openFile.launch(arrayOf("application/json","text/*"))},enabled=!busy){Text("恢复所有凭据")};TextButton(onClick={importText=""},enabled=!busy){Text("粘贴备份")}}
                            state.accounts.forEach {account ->
                                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                                    Checkbox(account.mid in selected,{checked -> selected=if(checked) selected+account.mid else selected-account.mid})
                                    TextButton(onClick={mid=account.mid;tab=0},modifier=Modifier.weight(1f)){Text("${account.displayName} UID ${account.mid}")}
                                    TextButton(onClick={work {repo.move(account.mid,-1)}},enabled=!busy){Text("上移")}
                                    TextButton(onClick={work {repo.move(account.mid,1)}},enabled=!busy){Text("下移")}
                                };Divider()
                            }
                            if(selected.isNotEmpty()) TextButton(onClick={confirmDelete=true},enabled=!busy){Text("删除选中账号 ${selected.size}",color=MaterialTheme.colors.error)}
                        }
                    }
                }
            }
            if(confirmDelete) AlertDialog(onDismissRequest={confirmDelete=false},title={Text("删除 ${selected.size} 个账号")},confirmButton={TextButton(onClick={confirmDelete=false;work {repo.removeMany(selected);selected=emptySet()}}){Text("删除")}},dismissButton={TextButton(onClick={confirmDelete=false}){Text("取消")}})
            importText?.let {value -> AlertDialog(onDismissRequest={importText=null},title={Text("粘贴备份")},text={OutlinedTextField(value,{importText=it},modifier=Modifier.heightIn(max=320.dp))},confirmButton={TextButton(onClick={work {pendingBackup=BackupCodec.decode(value);importText=null}}){Text("预览")}},dismissButton={TextButton(onClick={importText=null}){Text("取消")}})}
            pendingBackup?.let {backup ->
                var conflict by remember(backup) {mutableStateOf(ImportConflict.KEEP_METADATA)}
                var bindings by remember(backup) {mutableStateOf(false)}
                AlertDialog(onDismissRequest={pendingBackup=null},title={Text("恢复 ${backup.accounts.size} 个账号")},text={Column(Modifier.heightIn(max=380.dp).verticalScroll(rememberScrollState())) {
                    backup.accounts.forEach {Text("${it.displayName} UID ${it.mid}${if(state.accounts.any {a ->a.mid==it.mid}) "（已存在）" else ""}")}
                    Text("重复 UID")
                    listOf(ImportConflict.KEEP_METADATA to "更新凭据，保留本地备注和排序",ImportConflict.OVERWRITE to "使用备份覆盖",ImportConflict.SKIP to "跳过").forEach {(v,label) ->Row {RadioButton(conflict==v,{conflict=v});Text(label)}}
                    Row {Checkbox(bindings,{bindings=it});Text("恢复当前账号和用途")}
                }},confirmButton={TextButton(onClick={work {repo.restore(backup,conflict,bindings);pendingBackup=null;status="恢复完成"}}){Text("恢复")}},dismissButton={TextButton(onClick={pendingBackup=null}){Text("取消")}})
            }
            editor?.let {edit ->
                var raw by remember(edit) {mutableStateOf(edit.text)}
                AlertDialog(onDismissRequest={editor=null},title={Text("编辑凭据")},text={CredentialEditor(edit.kind,raw,{raw=it})},confirmButton={TextButton(onClick={work {
                    val a=repo.state.value.accounts.single {it.mid==edit.mid}
                    when {
                        edit.kind.startsWith("alias:") -> repo.credentialMetadata(a.mid,edit.kind.substringAfter(':'),alias=raw)
                        edit.kind=="cookies" -> repo.editCredentials(a.mid,edit.revision,cookies=BackupCodec.json.decodeFromString(ListSerializer(CookieRecord.serializer()),raw))
                        edit.kind=="merge" -> {
                            val cookies=when {raw.trim().startsWith("[") -> BackupCodec.json.decodeFromString(ListSerializer(CookieRecord.serializer()),raw);else -> parseCookieHeader(raw)}
                            repo.editCredentials(a.mid,edit.revision,cookies=mergeCookies(a.cookies,cookies))
                        }
                        edit.kind.startsWith("cookie:") || edit.kind=="newCookie" -> {
                            val c=BackupCodec.json.decodeFromString(CookieRecord.serializer(),raw)
                            val items=a.cookies.toMutableList()
                            if(edit.kind=="newCookie") items.add(c) else items[edit.kind.substringAfter(':').toInt()]=c
                            repo.editCredentials(a.mid,edit.revision,cookies=items)
                        }
                        else -> {
                            val c=BackupCodec.json.decodeFromString(AppCredential.serializer(),raw).copy(state="未验证")
                            val items=a.appCredentials.toMutableList()
                            if(edit.kind=="newApp") items.add(c) else items[edit.kind.substringAfter(':').toInt()]=c
                            repo.editCredentials(a.mid,edit.revision,apps=items)
                        }
                    };editor=null;status="已保存"
                }}){Text("保存")}},dismissButton={TextButton(onClick={editor=null}){Text("取消")}})
            }
        }}
    }
    @Composable private fun ExportButtons(text: String) {
        Row {TextButton(onClick={copy(text)},enabled=!busy){Text("复制备份")}
            TextButton(onClick={pendingOutput=text;saveFile.launch("aBiliAuth-${System.currentTimeMillis()}.json")},enabled=!busy){Text("保存文件")}
            TextButton(onClick={share(text)},enabled=!busy){Text("分享")}}
    }
}
class ExportState: ViewModel() {var text=""}
private data class EditPayload(val mid: Long,val revision: String,val kind: String,val text: String) {override fun toString()="EditPayload(mid=$mid)"}
@Composable private fun SecretRow(title: String,subtitle: String,value: String,copy: ()->Unit,edit: (() ->Unit)?=null,delete: (() ->Unit)?=null) {
    var visible by remember(title,subtitle,value) {mutableStateOf(false)}
    var menu by remember {mutableStateOf(false)}
    Card(elevation=0.dp,modifier=Modifier.fillMaxWidth()) {Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {Text(title,style=MaterialTheme.typography.subtitle1);if(subtitle.isNotEmpty()) Text(subtitle,style=MaterialTheme.typography.caption)}
            IconButton(onClick=copy){Icon(Icons.Default.ContentCopy,"复制")}
            Box {IconButton(onClick={menu=true}){Icon(Icons.Default.MoreVert,"更多")};DropdownMenu(menu,{menu=false}) {
                DropdownMenuItem(onClick={visible=!visible;menu=false}){Text(if(visible) "隐藏" else "显示")}
                edit?.let {DropdownMenuItem(onClick={menu=false;it()}){Text("编辑")}}
                delete?.let {DropdownMenuItem(onClick={menu=false;it()}){Text("删除",color=MaterialTheme.colors.error)}}
            }}
        }
        androidx.compose.foundation.text.selection.SelectionContainer {Text(if(visible) value.ifEmpty {"空"} else if(value.isEmpty()) "空" else "••••••••",style=MaterialTheme.typography.body2)}
    }}
}

@Composable private fun CredentialEditor(kind: String,raw: String,change: (String)->Unit) {
    val structured=kind.startsWith("cookie:") || kind=="newCookie" || kind.startsWith("app:") || kind=="newApp"
    var source by remember(kind) {mutableStateOf(!structured)}
    val obj=runCatching {BackupCodec.json.parseToJsonElement(raw) as? JsonObject}.getOrNull()
    Column(Modifier.fillMaxWidth().heightIn(max=400.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        if(structured) TextButton(onClick={source=!source}){Text(if(source) "字段编辑" else "原始 JSON")}
        if(source || obj==null) OutlinedTextField(raw,change,modifier=Modifier.fillMaxWidth(),label={Text(when {kind=="merge" -> "Cookie Header 或 JSON";kind.startsWith("alias:") -> "备注";else -> "JSON"})})
        else {
            val cookie=kind.startsWith("cookie:") || kind=="newCookie"
            val fields=if(cookie) listOf("name","value","domain","path","expiresAt") else listOf("platform","accessToken","refreshToken","alias","buvid","deviceId","expiresAt")
            fields.forEach {field ->
                val value=(obj[field] as? JsonPrimitive)?.contentOrNull.orEmpty()
                OutlinedTextField(value,{next ->
                    val item: JsonElement=if(field=="expiresAt") {if(next.isBlank()) JsonNull else next.toLongOrNull()?.let {JsonPrimitive(it)} ?: JsonPrimitive(next)} else JsonPrimitive(next)
                    change(BackupCodec.json.encodeToString(JsonObject.serializer(),JsonObject(obj.toMutableMap().apply {put(field,item)})))
                },label={Text(if(field=="expiresAt") "expiresAt（毫秒时间戳）" else field)},modifier=Modifier.fillMaxWidth())
            }
            if(cookie) listOf("secure","hostOnly","httpOnly").forEach {field ->
                val checked=(obj[field] as? JsonPrimitive)?.booleanOrNull ?: false
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked,{next ->change(BackupCodec.json.encodeToString(JsonObject.serializer(),JsonObject(obj.toMutableMap().apply {put(field,JsonPrimitive(next))})))})
                    Text(field)
                }
            }
        }
    }
}

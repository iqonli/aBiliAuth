// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.authorization

import io.github.iqonli.abiliauth.ui.AppDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import io.github.iqonli.abiliauth.ui.SectionLabel
import androidx.compose.runtime.saveable.rememberSaveable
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
import io.github.iqonli.abiliauth.ui.FloatingSnackbarHost
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.*

class QrAuthorizationActivity: ComponentActivity() {
    private val repo get()=(application as AuthApplication).accounts
    private var selectedMid by mutableStateOf<Long?>(null)
    private var credentialId by mutableStateOf("")
    private var message by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var loaded by mutableStateOf(false)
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
    override fun onSaveInstanceState(outState: Bundle) {
        selectedMid?.let { outState.putLong("mid", it) }
        outState.putString("credentialId", credentialId)
        super.onSaveInstanceState(outState)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedMid = (savedInstanceState?.getLong("mid") ?: intent.getLongExtra("mid", 0)).takeIf { it > 0 }
        credentialId = savedInstanceState?.getString("credentialId").orEmpty()
        setContent { AuthTheme {
            val state by repo.state.collectAsState()
            var raw by remember { mutableStateOf("") }
            var accountMenu by remember { mutableStateOf(false) }
            var credentialMenu by remember { mutableStateOf(false) }
            var paste by rememberSaveable { mutableStateOf(false) }
            val snackbar = remember { SnackbarHostState() }
            LaunchedEffect(message) {
                val text = message
                if (text.isNotBlank()) {
                    val pending = launch { snackbar.showSnackbar(text, duration = SnackbarDuration.Indefinite) }
                    delay(3000)
                    snackbar.currentSnackbarData?.dismiss()
                    pending.cancel()
                    message = ""
                }
            }
            LaunchedEffect(loaded, state.accounts, selectedMid) {
                if (!loaded) return@LaunchedEffect
                if (selectedMid == null || state.accounts.none { it.mid == selectedMid }) selectedMid = state.activeMid ?: state.accounts.firstOrNull()?.mid
                val account = state.accounts.find { it.mid == selectedMid }
                if (account != null && account.appCredentials.none { it.credentialId == credentialId }) {
                    credentialId = CredentialSelection.choose(account)?.credentialId.orEmpty()
                    prepared = null
                }
            }
            LaunchedEffect(Unit) { launchOperation { repo.load(); loaded = true } }
            Scaffold(
                modifier = Modifier.systemBarsPadding().imePadding(),
                snackbarHost = { FloatingSnackbarHost(snackbar) },
                topBar = {
                TopAppBar(backgroundColor = MaterialTheme.colors.surface, contentColor = MaterialTheme.colors.onSurface,
                    title = { Text("扫码授权") }, navigationIcon = { IconButton(onClick = { finish() }) { Icon(Icons.Default.ArrowBack, "返回") } })
            }) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                        SectionLabel("授权账号")
                        val account = state.accounts.find { it.mid == selectedMid }
                        val credential = account?.appCredentials?.find { it.credentialId == credentialId }
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box {
                                OutlinedButton(onClick = { accountMenu = true }, enabled = !busy && state.accounts.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                                        Text(account?.displayName ?: "选择账号")
                                        account?.let { Text("UID ${it.mid}", style = MaterialTheme.typography.caption) }
                                    }
                                    Icon(Icons.Default.ArrowDropDown, null)
                                }
                                DropdownMenu(accountMenu, { accountMenu = false }) {
                                    state.accounts.forEach { a ->
                                        DropdownMenuItem(enabled = !busy, onClick = { selectedMid = a.mid; credentialId = ""; prepared = null; service = null; accountMenu = false }) {
                                            Column { Text(a.displayName); Text("UID ${a.mid}", style = MaterialTheme.typography.caption) }
                                        }
                                    }
                                }
                            }
                            if (state.accounts.isEmpty() && !busy) Text("先添加账号和 APP 凭据")
                            Box {
                                OutlinedButton(onClick = { credentialMenu = true }, enabled = !busy && !account?.appCredentials.isNullOrEmpty(), modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                                        Text(credential?.let { it.alias.ifBlank { it.platform } } ?: "选择 APP 凭据")
                                        credential?.let { Text("${it.platform}  /  ${it.state}", style = MaterialTheme.typography.caption) }
                                    }
                                    Icon(Icons.Default.ArrowDropDown, null)
                                }
                                DropdownMenu(credentialMenu, { credentialMenu = false }) {
                                    account?.appCredentials?.forEachIndexed { index, c ->
                                        DropdownMenuItem(enabled = !busy, onClick = { credentialId = c.credentialId; prepared = null; service = null; credentialMenu = false }) {
                                            Column {
                                                Text(c.alias.ifBlank { "${c.platform} ${index + 1}" })
                                                Text("${c.state}${if (account?.defaultAppCredentialId == c.credentialId) "  默认" else ""}", style = MaterialTheme.typography.caption)
                                            }
                                        }
                                    }
                                }
                            }
                            if (account != null && account.appCredentials.isEmpty()) {
                                Text("缺少 APP 凭据")
                                TextButton(onClick = { startActivity(android.content.Intent(this@QrAuthorizationActivity, io.github.iqonli.abiliauth.ui.AccountDataActivity::class.java).putExtra("mid", account.mid)) }) { Text("管理凭据") }
                            }
                        }
                        SectionLabel("其他设备的登录二维码")
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { scanner.launch(Unit) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy && credentialId.isNotBlank()) { Icon(Icons.Default.CropFree, null); Spacer(Modifier.width(8.dp)); Text("扫描二维码") }
                            OutlinedButton(onClick = { image.launch("image/*") }, modifier = Modifier.fillMaxWidth(), enabled = !busy && credentialId.isNotBlank()) { Text("从图片识别") }
                            TextButton(onClick = { paste = !paste }) { Text(if (paste) "收起文本输入" else "输入二维码内容") }
                            if (paste) {
                                OutlinedTextField(raw, { raw = it }, label = { Text("二维码内容") }, modifier = Modifier.fillMaxWidth())
                                TextButton(onClick = { prepare(raw) }, enabled = !busy && credentialId.isNotBlank() && raw.isNotBlank()) { Text("读取请求") }
                            }
                            if (lastQr.isNotBlank() && prepared == null && !busy) TextButton(onClick = { prepare(lastQr) }, enabled = credentialId.isNotBlank()) { Text("使用所选凭据重试") }
                        }
                    }
                }
            }
            prepared?.let { p ->
                val account = state.accounts.find { it.mid == selectedMid }
                val credential = account?.appCredentials?.find { it.credentialId == credentialId }
                AppDialog(onDismissRequest = { if (!busy) prepared = null }, title = { Text("确认登录授权") },
                    text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${p.accountName}\nUID ${p.mid}")
                        Text(credential?.let { it.alias.ifBlank { it.platform } }.orEmpty())
                        Text(p.qr.type.localizedLabel())
                        p.location?.let { Text(it) }
                    } },
                    confirmButton = { TextButton(onClick = { launchOperation { service!!.confirm(p); prepared = null; lastQr = ""; message = "授权成功" } }, enabled = !busy) { Text(if (busy) "授权中" else "授权登录") } },
                    dismissButton = { TextButton(onClick = { prepared = null }, enabled = !busy) { Text("取消") } })
            }
        } }
    }
}

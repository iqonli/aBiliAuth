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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import kotlinx.serialization.json.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import io.github.iqonli.abiliauth.AuthApplication
import io.github.iqonli.abiliauth.data.*
import io.github.iqonli.abiliauth.authorization.CredentialCompletionService
import io.github.iqonli.abiliauth.authorization.AcquisitionDeferredException
import io.github.iqonli.abiliauth.authorization.AcquisitionIdentityMismatchException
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
            catch(e: Exception) {status=when(e) {is StorageException -> "账号数据读取失败";is LoginFailure -> e.message ?: "验证失败";is IllegalArgumentException -> "数据格式错误";is IllegalStateException -> e.message ?: "操作失败";else -> "操作失败"}}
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
    @OptIn(ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AuthTheme {
            val state by repo.state.collectAsState()
            val dialogMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.55f
            val mid = intent.getLongExtra("mid", 0).takeIf { it > 0 }
            val account = state.accounts.find { it.mid == mid }
            var tab by rememberSaveable { mutableStateOf(0) }
            var acquiring by rememberSaveable { mutableStateOf(false) }
            var acquiringNew by rememberSaveable { mutableStateOf(false) }
            var selectedTargets by remember(mid) { mutableStateOf(setOf<String>()) }
            var acquisitionResults by remember(mid) { mutableStateOf(emptyMap<String, String>()) }
            var acquisitionProgress by remember(mid) { mutableStateOf("") }
            var editor by remember { mutableStateOf<EditPayload?>(null) }
            var confirmDelete by remember { mutableStateOf(false) }
            var selected by remember { mutableStateOf(setOf<Long>()) }
            var importText by remember { mutableStateOf<String?>(null) }
            var advanced by rememberSaveable { mutableStateOf(false) }
            var manage by rememberSaveable { mutableStateOf(false) }
            var exportCookies by remember { mutableStateOf<String?>(null) }
            var rename by remember { mutableStateOf(false) }
            var deleteCredential by remember { mutableStateOf<(() -> Unit)?>(null) }
            fun openLogin(mode: String = "") {
                startActivity(Intent(this@AccountDataActivity, io.github.iqonli.abiliauth.MainActivity::class.java)
                    .putExtra("add", true)
                    .putExtra("mid", mid ?: 0)
                    .putExtra("mode", mode))
            }
            fun acquireSelected(account: BiliAccount) {
                val targets = selectedTargets.toList()
                if (targets.isEmpty()) return
                work {
                    var succeeded = 0
                    acquisitionProgress = "正在检查凭据"
                    var expectedRevision = account.revision
                    val service = CredentialCompletionService(this@AccountDataActivity)

                    for (target in targets) {
                        var acquired = false
                        val failures = mutableListOf<String>()
                        try {
                            val current = repo.state.value.accounts.single { it.mid == account.mid }
                            if (current.revision != expectedRevision) {
                                throw IllegalStateException("账号凭据已变化，请重新尝试")
                            }
                            val cookieSets = authorizationCookieSets(current)
                            val completeCookieSets = authorizationCookieSets(current, requireSession = true)
                            val platformPriority = when (target) {
                                "HD Token" -> listOf("android_hd", "android64", "android", "tv")
                                "TV Token" -> listOf("tv", "android_hd", "android64", "android")
                                "WEB Cookie" -> listOf("android64", "android_hd", "android", "tv")
                                else -> emptyList()
                            }
                            val sourceApps = authorizationAppCredentials(current).sortedWith(
                                compareBy<AppCredential> { platformPriority.indexOf(it.platform).let { index -> if (index < 0) Int.MAX_VALUE else index } }
                                    .thenByDescending { it.credentialId == current.defaultAppCredentialId }
                                    .thenByDescending { it.state == "已验证" }
                                    .thenByDescending { it.updatedAt }
                            )
                            if (sourceApps.isEmpty()) failures += "没有可用 APP Token"
                            if (cookieSets.isEmpty()) failures += "没有可用的 bili_jct 会话"

                            val orderedApps = mutableListOf<AppCredential>()
                            for (app in sourceApps) {
                                try {
                                    validateAppCredential(app, current.mid)
                                    orderedApps += app
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: AppCredentialRejected) {
                                    failures += "${app.platform} Token：${e.message ?: "验证拒绝"}"
                                } catch (e: LoginFailure) {
                                    if (e.message?.contains("HTTP 429") == true || e.message?.contains("-412") == true) {
                                        throw AcquisitionDeferredException("B 站限流，已暂停后续授权尝试")
                                    }
                                    failures += "${app.platform} Token 验证暂不可用：${e.message ?: "未知错误"}"
                                    orderedApps += app
                                } catch (e: Exception) {
                                    // A network/temporary validation error is not proof that a token is invalid.
                                    failures += "${app.platform} Token 验证暂不可用：${e.message ?: "未知错误"}"
                                    orderedApps += app
                                }
                            }

                            val attemptCount = orderedApps.size * cookieSets.size
                            var attemptIndex = 0
                            for (app in orderedApps) {
                                for (cookieSet in cookieSets) {
                                    attemptIndex++
                                    val latest = repo.state.value.accounts.single { it.mid == current.mid }
                                    if (latest.revision != expectedRevision) {
                                        throw IllegalStateException("账号凭据已变化，请重新尝试")
                                    }
                                    acquisitionProgress = "$target：正在尝试第 $attemptIndex/$attemptCount 条凭据路径（${app.platform}）"
                                    try {
                                        val candidate = service.acquire(target, latest, app, cookieSet)
                                        if (candidate.mid != null && candidate.mid != current.mid) {
                                            throw AcquisitionIdentityMismatchException("授权返回 UID 不一致，拒绝保存")
                                        }
                                        when (target) {
                                            "WEB Cookie" -> {
                                                val validated = try {
                                                    validateCandidate(candidate)
                                                } catch (e: LoginFailure) {
                                                    if (e.message?.contains("UID 不一致") == true) {
                                                        throw AcquisitionIdentityMismatchException(e.message ?: "授权 UID 不一致")
                                                    }
                                                    throw e
                                                }
                                                if (validated.mid != current.mid) throw AcquisitionIdentityMismatchException("WEB 授权 UID 不一致")
                                                repo.save(validated.copy(source = "${app.platform} Token 授权 WEB"),
                                                    expectedRevision = expectedRevision)
                                            }
                                            "HD Token", "TV Token" -> {
                                                val expectedPlatform = if (target == "HD Token") "android_hd" else "tv"
                                                val credential = candidate.apps.firstOrNull { it.platform == expectedPlatform }
                                                    ?: throw IllegalStateException("$target 授权未返回对应 Token")
                                                try {
                                                    validateAppCredential(credential, current.mid)
                                                } catch (e: AppCredentialRejected) {
                                                    if (e.message?.contains("UID 不一致") == true) throw AcquisitionIdentityMismatchException(e.message ?: "新 Token UID 不一致")
                                                    throw e
                                                }
                                                repo.save(BiliAccount(
                                                    mid = current.mid,
                                                    name = current.name,
                                                    appCredentials = listOf(credential.copy(state = "已验证")),
                                                    source = "${app.platform} Token 授权 $target",
                                                    webState = "未添加"
                                                ), expectedRevision = expectedRevision)
                                            }
                                        }
                                        acquired = true
                                        break
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: AcquisitionDeferredException) {
                                        throw e
                                    } catch (e: LoginFailure) {
                                        if (e.message?.contains("HTTP 429") == true || e.message?.contains("-412") == true) {
                                            throw AcquisitionDeferredException("B 站限流，已暂停后续授权尝试")
                                        }
                                        failures += "${app.platform} Token / Cookie 会话：${e.message ?: "获取失败"}"
                                    } catch (e: Exception) {
                                        if (e is AcquisitionIdentityMismatchException || (e is IllegalStateException && e.message == "账号凭据已变化，请重新尝试")) throw e
                                        failures += "${app.platform} Token / Cookie 会话：${e.message ?: "获取失败"}"
                                    }
                                }
                                if (acquired) break
                            }
                            if (!acquired && target in setOf("HD Token", "TV Token")) {
                                for ((cookieIndex, cookieSet) in completeCookieSets.withIndex()) {
                                    val latest = repo.state.value.accounts.single { it.mid == current.mid }
                                    if (latest.revision != expectedRevision) {
                                        throw IllegalStateException("账号凭据已变化，请重新尝试")
                                    }
                                    acquisitionProgress = "$target：Cookie 授权 ${cookieIndex + 1}/${completeCookieSets.size}"
                                    try {
                                        val candidate = service.acquireWithCookie(target, latest, cookieSet)
                                        if (candidate.mid != null && candidate.mid != current.mid) {
                                            throw AcquisitionIdentityMismatchException("授权返回 UID 不一致，拒绝保存")
                                        }
                                        val expectedPlatform = if (target == "HD Token") "android_hd" else "tv"
                                        val credential = candidate.apps.firstOrNull { it.platform == expectedPlatform }
                                            ?: throw IllegalStateException("$target Cookie 授权未返回对应 Token")
                                        try {
                                            validateAppCredential(credential, current.mid)
                                        } catch (e: AppCredentialRejected) {
                                            if (e.message?.contains("UID 不一致") == true) throw AcquisitionIdentityMismatchException(e.message ?: "新 Token UID 不一致")
                                            throw e
                                        }
                                        repo.save(BiliAccount(
                                            mid = current.mid,
                                            name = current.name,
                                            appCredentials = listOf(credential.copy(state = "已验证")),
                                            source = "Cookie 会话独立授权 $target",
                                            webState = "未添加"
                                        ), expectedRevision = expectedRevision)
                                        acquired = true
                                        break
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: AcquisitionDeferredException) {
                                        throw e
                                    } catch (e: LoginFailure) {
                                        if (e.message?.contains("HTTP 429") == true || e.message?.contains("-412") == true) {
                                            throw AcquisitionDeferredException("B 站限流，已暂停后续授权尝试")
                                        }
                                        failures += "Cookie 独立授权：${e.message ?: "获取失败"}"
                                    } catch (e: Exception) {
                                        if (e is AcquisitionIdentityMismatchException || (e is IllegalStateException && e.message == "账号凭据已变化，请重新尝试")) throw e
                                        failures += "Cookie 独立授权：${e.message ?: "获取失败"}"
                                    }
                                }
                            }

                            if (acquired) {
                                acquisitionResults = acquisitionResults + (target to "已获取")
                                expectedRevision = repo.state.value.accounts.single { it.mid == current.mid }.revision
                                selectedTargets = selectedTargets - target
                                succeeded++
                            } else {
                                val detail = failures.take(8).joinToString("；").ifBlank { "没有可执行的授权路径" }
                                acquisitionResults = acquisitionResults + (target to "全部 $target 授权路径均失败：$detail")
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: AcquisitionIdentityMismatchException) {
                            throw e
                        } catch (e: AcquisitionDeferredException) {
                            throw e
                        } catch (e: LoginFailure) {
                            if (e.message?.contains("HTTP 429") == true || e.message?.contains("-412") == true) {
                                throw AcquisitionDeferredException("B 站限流，已暂停后续授权尝试")
                            }
                            acquisitionResults = acquisitionResults + (target to (e.message ?: "获取失败"))
                        } catch (e: Exception) {
                            acquisitionResults = acquisitionResults + (target to (e.message ?: "获取失败"))
                            if (e is AcquisitionIdentityMismatchException || e.message == "账号凭据已变化，请重新尝试") throw e
                        }
                    }
                    acquisitionProgress = if (succeeded == targets.size) "获取完成" else if (succeeded > 0) "部分获取成功" else "获取未完成"
                    status = if (succeeded > 0) {
                        if (acquiringNew) "新凭证获取完成" else "凭证补全完成"
                    } else "未能获取所选凭据"
                }
            }
            val snackbar = remember { SnackbarHostState() }
            BackHandler(manage && mid==null) {manage=false;selected=emptySet()}
            BackHandler(acquiring) { if (!busy) { acquiring = false; acquiringNew = false } }
            LaunchedEffect(Unit) { work { repo.load(); ready = true } }
            LaunchedEffect(status) {
                val message = status
                if (message.isNotBlank()) {
                    val pending = launch { snackbar.showSnackbar(message, duration = SnackbarDuration.Indefinite) }
                    delay(3000)
                    snackbar.currentSnackbarData?.dismiss()
                    pending.cancel()
                    status = ""
                }
            }
            fun verifyCookie(a: BiliAccount) {
                work {
                    try {
                        val validated = validateCandidate(LoginCandidate(a.cookies, mid = a.mid, source = a.source))
                        repo.markWebState(a.mid, a.revision, validated.webState)
                        status = "验证通过"
                    } catch (e: LoginFailure) {
                        if (e.message == "登录已失效" || e.message?.contains("-101") == true) {
                            repo.markWebState(a.mid, a.revision, "已失效")
                        }
                        throw e
                    }
                }
            }
            Scaffold(
                modifier = Modifier.systemBarsPadding().imePadding(),
                snackbarHost = { FloatingSnackbarHost(snackbar) },
                topBar = {
                    TopAppBar(
                        backgroundColor = MaterialTheme.colors.surface,
                        contentColor = MaterialTheme.colors.onSurface,
                        title = { Text(if (acquiring) if (acquiringNew) "获取新凭证" else "凭证补全" else if (mid == null) "备份与恢复" else account?.displayName ?: "账号") },
                        navigationIcon = { IconButton(onClick = { if (acquiring) { acquiring = false; acquiringNew = false } else finish() }, enabled = !busy) { Icon(Icons.Default.ArrowBack, "返回") } }
                    )
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (!ready && !busy) TextButton(onClick = { work { repo.load(); ready = true } }, modifier = Modifier.padding(16.dp)) { Text("重新读取账号") }
                    if (ready) {
                        val a = account
                        if (mid != null && a == null) Text("账号不存在", modifier = Modifier.padding(16.dp))
                        else if (a != null) {
                            if (acquiring) {
                                CredentialCompletionPage(
                                    account = a,
                                    includeExisting = acquiringNew,
                                    selectedTargets = selectedTargets,
                                    onSelectionChange = { name, checked ->
                                        selectedTargets = if (checked) selectedTargets + name else selectedTargets - name
                                    },
                                    results = acquisitionResults,
                                    progress = acquisitionProgress,
                                    busy = busy,
                                    onSelectAll = {
                                        val hasCookieSession = authorizationCookieSets(a).isNotEmpty()
                                        val hasAppToken = authorizationAppCredentials(a).isNotEmpty()
                                        val canAcquireHdOrTv = (hasAppToken && hasCookieSession) || authorizationCookieSets(a, requireSession = true).isNotEmpty()
                                        selectedTargets = buildSet {
                                            if (canAcquireHdOrTv && (acquiringNew || a.appCredentials.none { it.platform in setOf("android_hd", "android", "android64") && isUsableAppCredential(it) })) add("HD Token")
                                            if (canAcquireHdOrTv && (acquiringNew || a.appCredentials.none { it.platform == "tv" && isUsableAppCredential(it) })) add("TV Token")
                                            val hasWebCookie = (a.webState != "已失效" && hasUsableWebSession(a.cookies)) ||
                                                a.webSessions.any { session -> hasUsableWebSession(session.cookies) }
                                            if (hasAppToken && hasCookieSession && (acquiringNew || !hasWebCookie)) add("WEB Cookie")
                                        }
                                    },
                                    onClear = { selectedTargets = emptySet() },
                                    onTry = { acquireSelected(a) },
                                    onLogin = { openLogin(it) }
                                )
                            } else {
                                ScrollableTabRow(
                                    selectedTabIndex = tab,
                                    edgePadding = 0.dp,
                                    backgroundColor = MaterialTheme.colors.surface,
                                    contentColor = MaterialTheme.colors.primary
                                ) {
                                    listOf("账号信息", "HD Token", "TV Token", "WEB Cookie").forEachIndexed { index, title ->
                                        Tab(tab == index, { tab = index }, text = { Text(title) })
                                    }
                                }
                                key(tab, a.mid) {
                                    Column(
                                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        when (tab) {
                                            0 -> {
                                                Text(a.name.ifBlank { a.displayName }, style = MaterialTheme.typography.h6)
                                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                    Text("UID ${a.mid}", style = MaterialTheme.typography.body2, modifier = Modifier.weight(1f))
                                                    TextButton(onClick = { copy(a.mid.toString()) }) { Text("复制 UID") }
                                                }
                                                if (a.note.isNotBlank()) Text(a.note)
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(onClick = {
                                                        acquiring = true
                                                        acquiringNew = false
                                                        selectedTargets = emptySet()
                                                        acquisitionResults = emptyMap()
                                                        acquisitionProgress = ""
                                                    }, enabled = !busy, modifier = Modifier.weight(1f)) {
                                                        Text("凭证补全")
                                                    }
                                                    OutlinedButton(onClick = {
                                                        acquiring = true
                                                        acquiringNew = true
                                                        selectedTargets = emptySet()
                                                        acquisitionResults = emptyMap()
                                                        acquisitionProgress = ""
                                                    }, enabled = !busy, modifier = Modifier.weight(1f)) {
                                                        Text("获取新凭证")
                                                    }
                                                }
                                                FlowRow {
                                                    TextButton(onClick = { rename = true }, enabled = !busy) { Text("编辑备注") }
                                                    TextButton(onClick = { work { repo.activate(a.mid); status = "已设为当前账号" } }, enabled = !busy && state.activeMid != a.mid) {
                                                        Text(if (state.activeMid == a.mid) "当前账号" else "设为当前账号")
                                                    }
                                                    TextButton(onClick = {
                                                        startActivity(Intent(this@AccountDataActivity, io.github.iqonli.abiliauth.authorization.QrAuthorizationActivity::class.java).putExtra("mid", a.mid))
                                                    }, enabled = !busy) { Text("扫码授权") }
                                                    TextButton(onClick = { selected = setOf(a.mid); confirmDelete = true }, enabled = !busy) {
                                                        Text("删除账号", color = MaterialTheme.colors.error)
                                                    }
                                                }
                                                Divider()
                                                Text("导出此账号", style = MaterialTheme.typography.subtitle1)
                                                ExportButtons(BackupCodec.encode(state, a.mid))
                                                TextButton(onClick = { copy(BackupCodec.json.encodeToString(PublicAccount.serializer(), PublicAccount(a.mid, a.name, a.alias, a.face, a.note))) }) { Text("复制公开资料") }
                                                TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "收起预留配置" else "预留配置") }
                                                if (advanced) {
                                                    listOf("RECOMMENDATION" to "推荐", "WATCH_HISTORY" to "观看记录", "PLAYBACK" to "视频取流").forEach { (purpose, title) ->
                                                        Text(title, style = MaterialTheme.typography.subtitle2)
                                                        Text(state.purposes[purpose]?.let { id -> state.accounts.find { it.mid == id }?.displayName } ?: "跟随当前账号")
                                                        FlowRow {
                                                            TextButton(onClick = { work { repo.setPurpose(purpose, a.mid) } }, enabled = !busy) { Text("使用此账号") }
                                                            TextButton(onClick = { work { repo.setPurpose(purpose, null) } }, enabled = !busy) { Text("跟随当前账号") }
                                                        }
                                                    }
                                                }
                                            }
                                            1, 2 -> {
                                                val credentials = if (tab == 1) a.appCredentials.filter { it.platform != "tv" }
                                                    else a.appCredentials.filter { it.platform == "tv" }
                                                Text("${credentials.size} 组凭据", style = MaterialTheme.typography.h6)
                                                if (credentials.isEmpty()) {
                                                    Text("未添加")
                                                    OutlinedButton(onClick = { acquiring = true; acquiringNew = false; selectedTargets = emptySet(); acquisitionResults = emptyMap(); acquisitionProgress = "" }) {
                                                        Text("凭证补全")
                                                    }
                                                }
                                                credentials.forEach { c ->
                                                    val originalIndex = a.appCredentials.indexOfFirst { it.credentialId == c.credentialId }
                                                    key(c.credentialId) {
                                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            Text(c.alias.ifBlank { "${c.platform} ${originalIndex + 1}" }, style = MaterialTheme.typography.subtitle1)
                                                            Text("${c.platform} ${c.state}", style = MaterialTheme.typography.caption)
                                                            Row(
                                                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                TextButton(onClick = { work { repo.credentialMetadata(a.mid, c.credentialId, setDefault = true) } }, enabled = !busy && a.defaultAppCredentialId != c.credentialId) {
                                                                    Text(if (a.defaultAppCredentialId == c.credentialId) "默认凭据" else "设为默认")
                                                                }
                                                                TextButton(onClick = { editor = EditPayload(a.mid, a.revision, "alias:" + c.credentialId, c.alias) }, enabled = !busy) { Text("备注") }
                                                                TextButton(onClick = {
                                                                    work {
                                                                        validateAppCredential(c, a.mid)
                                                                        repo.markAppState(a.mid, a.revision, c.credentialId, "已验证")
                                                                        status = "验证通过"
                                                                    }
                                                                }, enabled = !busy) { Text("验证") }
                                                            }
                                                            SecretRow("access_token", "", c.accessToken, { copy(c.accessToken) },
                                                                edit = { editor = EditPayload(a.mid, a.revision, "app:$originalIndex", BackupCodec.json.encodeToString(AppCredential.serializer(), c)) },
                                                                delete = { deleteCredential = {
                                                                    work { repo.editCredentials(a.mid, a.revision, apps = a.appCredentials.filterNot { it.credentialId == c.credentialId }) }
                                                                } }, enabled = !busy)
                                                            SecretRow("refresh_token", "", c.refreshToken, { copy(c.refreshToken) })
                                                        }
                                                        Divider()
                                                    }
                                                }
                                                TextButton(onClick = {
                                                    val platform = if (tab == 1) "android_hd" else "tv"
                                                    editor = EditPayload(a.mid, a.revision, "newApp", BackupCodec.json.encodeToString(AppCredential.serializer(), AppCredential(platform, "")))
                                                }, enabled = !busy) { Text(if (tab == 1) "新增 HD Token" else "新增 TV Token") }
                                            }
                                            3 -> {
                                                Text("${a.cookies.size} 项 Cookie", style = MaterialTheme.typography.h6)
                                                if (a.cookies.isNotEmpty()) {
                                                    Text("当前会话 ${a.webSessionAlias.ifBlank { "未命名" }}", style = MaterialTheme.typography.caption)
                                                }
                                                if (a.cookies.isEmpty()) {
                                                    Text("未添加", style = MaterialTheme.typography.body2)
                                                    OutlinedButton(onClick = { acquiring = true; acquiringNew = false; selectedTargets = emptySet(); acquisitionResults = emptyMap(); acquisitionProgress = "" }, enabled = !busy) { Text("凭证补全") }
                                                } else if (a.webState == "已登录") {
                                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                        Text("已登录", style = MaterialTheme.typography.body2, modifier = Modifier.weight(1f))
                                                        TextButton(onClick = { verifyCookie(a) }, enabled = !busy) { Text("验证 Cookie") }
                                                    }
                                                } else {
                                                    Button(onClick = { verifyCookie(a) }, enabled = !busy) {
                                                        Text("未登录，点击验证 Cookie")
                                                    }
                                                }
                                                val cookieJson = BackupCodec.json.encodeToString(ListSerializer(CookieRecord.serializer()), a.cookies)
                                                Row(
                                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    TextButton(onClick = { copy(cookieHeader(a.cookies, "https://api.bilibili.com/".toHttpUrl())) }) { Text("复制 Header") }
                                                    TextButton(onClick = { exportCookies = cookieJson }) { Text("导出 JSON") }
                                                    TextButton(onClick = { editor = EditPayload(a.mid, a.revision, "cookies", cookieJson) }, enabled = !busy) { Text("编辑 JSON") }
                                                    TextButton(onClick = { editor = EditPayload(a.mid, a.revision, "merge", "") }, enabled = !busy) { Text("合并导入") }
                                                }
                                                a.cookies.forEachIndexed { i, c ->
                                                    key(c.name, c.domain, c.path, i) {
                                                        SecretRow(c.name, "${c.domain}${c.path}", c.value, { copy(c.value) },
                                                            edit = { editor = EditPayload(a.mid, a.revision, "cookie:$i", BackupCodec.json.encodeToString(CookieRecord.serializer(), c)) },
                                                            delete = { deleteCredential = {
                                                                work { repo.editCredentials(a.mid, a.revision, cookies = a.cookies.filterIndexed { index, _ -> index != i }) }
                                                            } }, enabled = !busy)
                                                    }
                                                    Divider()
                                                }
                                                TextButton(onClick = { editor = EditPayload(a.mid, a.revision, "newCookie", BackupCodec.json.encodeToString(CookieRecord.serializer(), CookieRecord("", ""))) }, enabled = !busy) { Text("新增 Cookie") }
                                                if (a.webRefreshToken.isNotBlank()) SecretRow("WEB 刷新凭据", "", a.webRefreshToken, { copy(a.webRefreshToken) })
                                                if (a.webSessions.isNotEmpty()) {
                                                    Text("历史会话", style = MaterialTheme.typography.h6)
                                                    a.webSessions.forEachIndexed { i, session ->
                                                        Column {
                                                            Text(session.alias.ifBlank { "历史会话" }, style = MaterialTheme.typography.subtitle1)
                                                            Text("${session.source}  ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(session.capturedAt))}", style = MaterialTheme.typography.caption)
                                                            TextButton(onClick = { work { repo.useWebSession(a.mid, a.revision, i); status = "已切换 WEB 会话" } }, enabled = !busy) { Text("切换到此会话") }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                            SectionLabel("导出")
                            Text("${state.accounts.size} 个账号及全部凭据", modifier = Modifier.padding(16.dp))
                            Text("明文 JSON", style = MaterialTheme.typography.caption, modifier = Modifier.padding(horizontal = 16.dp))
                            Column(Modifier.padding(horizontal = 16.dp)) { ExportButtons(BackupCodec.encode(state)) }
                            Divider(Modifier.padding(vertical = 16.dp))
                            SectionLabel("恢复")
                            ActionRow("选择备份文件", icon = Icons.Default.FolderOpen, enabled = !busy) { openFile.launch(arrayOf("application/json", "text/*")) }
                            ActionRow("粘贴 JSON", icon = Icons.Default.ContentPaste, enabled = !busy) { importText = "" }
                            Divider(Modifier.padding(vertical = 16.dp))
                            ActionRow(if (manage) "收起批量管理" else "批量管理账号", icon = Icons.Default.Checklist) { manage = !manage }
                            if (manage) {
                                FlowRow(Modifier.padding(horizontal = 16.dp)) {
                                    TextButton(onClick = { selected = state.accounts.map { it.mid }.toSet() }) { Text("全选") }
                                    TextButton(onClick = { selected = emptySet() }) { Text("清空选择") }
                                    TextButton(onClick = { confirmDelete = true }, enabled = !busy && selected.isNotEmpty()) { Text("删除 ${selected.size} 个账号", color = MaterialTheme.colors.error) }
                                }
                                state.accounts.forEach { item ->
                                    Row(Modifier.fillMaxWidth().clickable { selected = if (item.mid in selected) selected - item.mid else selected + item.mid }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(item.mid in selected, onCheckedChange = null, modifier = Modifier.padding(end = 16.dp))
                                        Column { Text(item.displayName); Text("UID ${item.mid}", style = MaterialTheme.typography.caption) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            exportCookies?.let { json ->
                AppDialog(onDismissRequest = { exportCookies = null }, title = { Text("导出 Cookie 为 JSON") },
                    text = { ExportButtons(json) { exportCookies = null } },
                    confirmButton = { TextButton(onClick = { exportCookies = null }) { Text("关闭") } })
            }
            if (rename && account != null) {
                var alias by remember(account.mid) { mutableStateOf(account.alias) }
                var note by remember(account.mid) { mutableStateOf(account.note) }
                AppDialog(onDismissRequest = { rename = false }, title = { Text("编辑备注") },
                    text = { DialogScrollColumn() {
                        OutlinedTextField(alias, { alias = it }, modifier = Modifier.fillMaxWidth(), label = { Text("备注名称") }, singleLine = true)
                        OutlinedTextField(note, { note = it }, modifier = Modifier.fillMaxWidth().heightIn(min = minOf(96.dp, dialogMaxHeight * 0.65f), max = dialogMaxHeight * 0.65f), label = { Text("说明") }, maxLines = 8)
                    } },
                    confirmButton = { TextButton(onClick = { work { repo.rename(account.mid, alias, note); rename = false; status = "已保存" } }, enabled = !busy) { Text("保存") } },
                    dismissButton = { TextButton(onClick = { rename = false }) { Text("取消") } })
            }
            deleteCredential?.let { action ->
                AppDialog(onDismissRequest = { deleteCredential = null }, title = { Text("删除此凭据？") },
                    confirmButton = { TextButton(onClick = { deleteCredential = null; action() }, enabled = !busy) { Text("删除") } },
                    dismissButton = { TextButton(onClick = { deleteCredential = null }) { Text("取消") } })
            }
            if(confirmDelete) AppDialog(onDismissRequest={confirmDelete=false},title={Text("删除 ${selected.size} 个账号")},confirmButton={TextButton(onClick={confirmDelete=false;work {repo.removeMany(selected);selected=emptySet();if(mid!=null) withContext(Dispatchers.Main) {finish()}}}){Text("删除")}},dismissButton={TextButton(onClick={confirmDelete=false}){Text("取消")}})
            importText?.let {value -> AppDialog(
                onDismissRequest={importText=null},
                title={Text("粘贴备份")},
                text={OutlinedTextField(value,{importText=it},modifier=Modifier.fillMaxWidth().heightIn(min=minOf(120.dp,dialogMaxHeight),max=dialogMaxHeight),maxLines=8)},
                confirmButton={TextButton(onClick={work {pendingBackup=BackupCodec.decode(value);importText=null}}){Text("预览")}},
                dismissButton={TextButton(onClick={importText=null}){Text("取消")}}
            )}
            pendingBackup?.let {backup ->
                var conflict by remember(backup) {mutableStateOf(ImportConflict.KEEP_METADATA)}
                var bindings by remember(backup) {mutableStateOf(false)}
                AppDialog(onDismissRequest={pendingBackup=null},title={Text("恢复 ${backup.accounts.size} 个账号")},text={DialogScrollColumn() {
                    backup.accounts.forEach {Text("${it.displayName} UID ${it.mid}${if(state.accounts.any {a ->a.mid==it.mid}) "（已存在）" else ""}")}
                    Text("重复 UID")
                    listOf(ImportConflict.KEEP_METADATA to "更新凭据，保留本地备注和排序",ImportConflict.OVERWRITE to "使用备份覆盖",ImportConflict.SKIP to "跳过").forEach {(v,label) ->Row(Modifier.fillMaxWidth().clickable(enabled=!busy) {conflict=v},verticalAlignment=Alignment.CenterVertically) {RadioButton(conflict==v,null,enabled=!busy);Text(label,modifier=Modifier.weight(1f).padding(vertical=12.dp))}}
                    Row(Modifier.fillMaxWidth().clickable(enabled=!busy) {bindings=!bindings},verticalAlignment=Alignment.CenterVertically) {Checkbox(bindings,null,enabled=!busy);Text("恢复当前账号和用途",modifier=Modifier.weight(1f))}
                }},confirmButton={TextButton(onClick={work {repo.restore(backup,conflict,bindings);pendingBackup=null;status="恢复完成"}}){Text("恢复")}},dismissButton={TextButton(onClick={pendingBackup=null}){Text("取消")}})
            }
            editor?.let {edit ->
                var raw by remember(edit) {mutableStateOf(edit.text)}
                AppDialog(onDismissRequest={editor=null},title={Text("编辑凭据")},text={CredentialEditor(edit.kind,raw,{raw=it})},confirmButton={TextButton(onClick={work {
                    val a=repo.state.value.accounts.single {it.mid==edit.mid}
                    check(a.revision==edit.revision) {"凭据已更新，请重新打开"}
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
    @OptIn(ExperimentalLayoutApi::class)
    @Composable private fun ExportButtons(text: String, onAction: () -> Unit = {}) {
        FlowRow {
            TextButton(onClick={copy(text); onAction()}, enabled=!busy) { Text("复制 JSON") }
            TextButton(onClick={pendingOutput=text; saveFile.launch("aBiliAuth-${System.currentTimeMillis()}.json"); onAction()}, enabled=!busy) { Text("保存文件") }
            TextButton(onClick={share(text); onAction()}, enabled=!busy) { Text("分享") }
        }
    }
}
class ExportState: ViewModel() {var text=""}
private data class EditPayload(val mid: Long,val revision: String,val kind: String,val text: String) {override fun toString()="EditPayload(mid=$mid)"}
@Composable private fun SecretRow(title: String,subtitle: String,value: String,copy: ()->Unit,edit: (() ->Unit)?=null,delete: (() ->Unit)?=null,enabled: Boolean=true) {
    var visible by remember(title,subtitle,value) {mutableStateOf(false)}
    var menu by remember {mutableStateOf(false)}
    Column(Modifier.fillMaxWidth()) {Column(Modifier.padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {Text(title,style=MaterialTheme.typography.subtitle1);if(subtitle.isNotEmpty()) Text(subtitle,style=MaterialTheme.typography.caption)}
            IconButton(onClick=copy){Icon(Icons.Default.ContentCopy,"复制")}
            Box {IconButton(onClick={menu=true}){Icon(Icons.Default.MoreVert,"更多")};DropdownMenu(menu,{menu=false}) {
                DropdownMenuItem(onClick={visible=!visible;menu=false}){Text(if(visible) "隐藏" else "显示")}
                edit?.let {DropdownMenuItem(enabled=enabled,onClick={menu=false;it()}){Text("编辑")}}
                delete?.let {DropdownMenuItem(enabled=enabled,onClick={menu=false;it()}){Text("删除",color=MaterialTheme.colors.error)}}
            }}
        }
        androidx.compose.foundation.text.selection.SelectionContainer {Text(if(visible) value.ifEmpty {"空"} else if(value.isEmpty()) "空" else "••••••••",style=MaterialTheme.typography.body2)}
    }}
}

@Composable private fun CredentialEditor(kind: String,raw: String,change: (String)->Unit) {
    val structured=kind.startsWith("cookie:") || kind=="newCookie" || kind.startsWith("app:") || kind=="newApp"
    var source by remember(kind) {mutableStateOf(!structured)}
    val obj=runCatching {BackupCodec.json.parseToJsonElement(raw) as? JsonObject}.getOrNull()
    val dialogMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.55f
    DialogScrollColumn() {
        if(structured) TextButton(onClick={source=!source}){Text(if(source) "字段编辑" else "原始 JSON")}
        if(source || obj==null) OutlinedTextField(
            raw, change,
            modifier = Modifier.fillMaxWidth().heightIn(min = minOf(120.dp, dialogMaxHeight * 0.8f), max = dialogMaxHeight * 0.8f),
            label = { Text(when { kind == "merge" -> "Cookie Header 或 JSON"; kind.startsWith("alias:") -> "备注"; else -> "JSON" }) },
            maxLines = 8
        )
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


private fun isUsableAppCredential(credential: AppCredential): Boolean {
    val now = System.currentTimeMillis()
    return credential.accessToken.isNotBlank() && credential.state != "已失效" &&
        credential.state != "已过期" && (credential.expiresAt == null || credential.expiresAt > now)
}

private fun authorizationAppCredentials(account: BiliAccount): List<AppCredential> =
    account.appCredentials.filter { credential ->
        credential.platform in setOf("tv", "android_hd", "android", "android64") && isUsableAppCredential(credential)
    }.sortedWith(
        compareByDescending<AppCredential> { it.credentialId == account.defaultAppCredentialId }
            .thenByDescending { it.state == "已验证" }.thenByDescending { it.updatedAt }
    )

private fun authorizationAppCredential(account: BiliAccount): AppCredential? =
    authorizationAppCredentials(account).firstOrNull()

private fun isUnexpiredCookie(cookie: CookieRecord): Boolean =
    cookie.expiresAt == null || cookie.expiresAt > System.currentTimeMillis()

private fun hasUsableWebSession(cookies: List<CookieRecord>): Boolean {
    val hasSessdata = cookies.any {
        it.name == "SESSDATA" && it.value.isNotBlank() && isUnexpiredCookie(it)
    }
    if (!hasSessdata) return false
    val csrfCookies = cookies.filter { it.name == "bili_jct" }
    return csrfCookies.isEmpty() || csrfCookies.any {
        it.value.isNotBlank() && isUnexpiredCookie(it)
    }
}

private fun authorizationCookieSets(
    account: BiliAccount,
    requireSession: Boolean = false
): List<List<CookieRecord>> {
    val sessions = listOf(account.cookies) +
        account.webSessions.sortedByDescending { it.capturedAt }.map { it.cookies }
    return sessions.map { cookies -> cookies.filter(::isUnexpiredCookie) }
        .filter { cookies ->
            val sessdata = cookies.filter { it.name == "SESSDATA" && it.value.isNotBlank() }
            val csrf = cookies.filter { it.name == "bili_jct" && it.value.isNotBlank() }
            val uid = cookies.filter { it.name == "DedeUserID" && it.value.isNotBlank() }
            csrf.size == 1 &&
                (uid.isEmpty() || (uid.size == 1 && uid.single().value.toLongOrNull() == account.mid)) &&
                (!requireSession || (sessdata.size == 1 && uid.size == 1 && uid.single().value.toLongOrNull() == account.mid))
        }
        .distinctBy { cookies -> cookies }
}

private fun authorizationCookieSet(account: BiliAccount): List<CookieRecord>? =
    authorizationCookieSets(account).firstOrNull()

private data class MissingCredentialOption(
    val name: String,
    val canAutoAcquire: Boolean,
    val description: String,
    val fallbackMode: String
)

@Composable
private fun CredentialCompletionPage(
    account: BiliAccount,
    includeExisting: Boolean,
    selectedTargets: Set<String>,
    onSelectionChange: (String, Boolean) -> Unit,
    results: Map<String, String>,
    progress: String,
    busy: Boolean,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onTry: () -> Unit,
    onLogin: (String) -> Unit
) {
    val androidCredentials = account.appCredentials.filter {
        it.platform in setOf("android_hd", "android", "android64")
    }
    val usableAndroidCredentials = androidCredentials.count(::isUsableAppCredential)
    val tvCredentials = account.appCredentials.filter { it.platform == "tv" }
    val usableTvCredentials = tvCredentials.count(::isUsableAppCredential)
    val currentWeb = account.webState != "已失效" && hasUsableWebSession(account.cookies)
    val historyWebCount = account.webSessions.count { session -> hasUsableWebSession(session.cookies) }
    val hasWeb = currentWeb || historyWebCount > 0
    val hasCookieSession = authorizationCookieSets(account).isNotEmpty()
    val hasAppToken = authorizationAppCredentials(account).isNotEmpty()
    val canAutoAcquire = hasAppToken && hasCookieSession
    val canAcquireHdOrTv = (hasAppToken && hasCookieSession) || authorizationCookieSets(account, requireSession = true).isNotEmpty()

    val available = listOf(
        Triple("HD Token", usableAndroidCredentials > 0, "${usableAndroidCredentials}/${androidCredentials.size} 组可用"),
        Triple("TV Token", usableTvCredentials > 0, "${usableTvCredentials}/${tvCredentials.size} 组可用"),
        Triple("WEB Cookie", hasWeb, if (hasWeb) "当前 ${if (currentWeb) "有" else "无"}，历史 $historyWebCount 组" else "")
    )
    val missing = if (includeExisting) {
        listOf(
            MissingCredentialOption(
                "HD Token", canAcquireHdOrTv,
                if (canAcquireHdOrTv) "使用可用 Token 和 Cookie 会话获取 HD Token。"
                else "缺少 bili_jct，可改用扫码登录。",
                "hd"
            ),
            MissingCredentialOption(
                "TV Token", canAcquireHdOrTv,
                if (canAcquireHdOrTv) "使用可用 Token 和 Cookie 会话获取 TV Token。"
                else "缺少 bili_jct，可改用扫码登录。",
                "tv"
            ),
            MissingCredentialOption(
                "WEB Cookie", canAutoAcquire,
                if (canAutoAcquire) "使用现有 Token 和 Cookie 会话获取 WEB Cookie。"
                else "缺少可用 Token 或 bili_jct，可改用扫码登录。",
                "web"
            )
        )
    } else buildList {
        if (usableAndroidCredentials == 0) add(MissingCredentialOption(
            "HD Token", canAcquireHdOrTv, if (canAcquireHdOrTv) "依次尝试所有可用 APP Token 与 Cookie 会话。" else "缺少可用授权凭据，需要重新登录。", "hd"
        ))
        if (usableTvCredentials == 0) add(MissingCredentialOption(
            "TV Token", canAcquireHdOrTv,
            if (canAcquireHdOrTv) "使用现有 HD Token 和 bili_jct 授权获取。" else "需要 HD Token 和 bili_jct，可改用 TV 扫码登录。",
            "tv"
        ))
        if (!hasWeb) add(MissingCredentialOption(
            "WEB Cookie", canAutoAcquire,
            if (canAutoAcquire) "使用现有 HD Token 和 bili_jct 授权获取。" else "需要 HD Token 和 bili_jct，可改用 WEB 扫码登录。",
            "web"
        ))
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("已有凭证", style = MaterialTheme.typography.h6)
        if (available.none { it.second }) {
            Text("暂无凭据", style = MaterialTheme.typography.body2)
        } else {
            available.filter { it.second }.forEach { (name, _, detail) ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(Color(0x1F2E7D32L), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(name, style = MaterialTheme.typography.subtitle1, modifier = Modifier.weight(1f))
                    Text(detail, style = MaterialTheme.typography.body2, color = MaterialTheme.colors.onSurface.copy(alpha = .72f))
                    Spacer(Modifier.width(8.dp))
                    Text("已获取", color = Color(0xFF2E7D32), style = MaterialTheme.typography.caption)
                }
            }
        }

        Divider()
        if (progress.isNotBlank()) {
            Text(progress, color = MaterialTheme.colors.primary, style = MaterialTheme.typography.body2)
        }
        Text(
            if (includeExisting) "获取新凭证" else "凭证补全",
            style = MaterialTheme.typography.subtitle1
        )
        if (missing.isEmpty()) {
            Text(if (includeExisting) "暂无可获取项目" else "凭证已齐全")
        } else {
            missing.forEach { option ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = option.name in selectedTargets,
                            onCheckedChange = { onSelectionChange(option.name, it) },
                            enabled = option.canAutoAcquire && !busy
                        )
                        Column(Modifier.weight(1f)) {
                            Text(option.name, style = MaterialTheme.typography.body1)
                            Text(
                                option.description,
                                style = MaterialTheme.typography.caption,
                                color = MaterialTheme.colors.onSurface.copy(alpha = .65f)
                            )
                        }
                        if (!option.canAutoAcquire || option.fallbackMode.isNotBlank()) {
                            TextButton(onClick = { onLogin(option.fallbackMode) }, enabled = !busy) {
                                Text(when (option.fallbackMode) {
                                    "hd" -> "HD 二维码登录"
                                    "" -> "前往登录"
                                    else -> "扫码登录"
                                })
                            }
                        }
                    }
                    results[option.name]?.takeIf { it != "已获取" }?.let { error ->
                        Text(
                            error,
                            color = MaterialTheme.colors.error,
                            style = MaterialTheme.typography.caption,
                            modifier = Modifier.padding(start = 48.dp)
                        )
                    }
                }
            }
        }

        if (missing.any { it.canAutoAcquire }) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onSelectAll, enabled = !busy) { Text("全选可获取") }
                TextButton(onClick = onClear, enabled = !busy && selectedTargets.isNotEmpty()) { Text("清空选择") }
            }
        }
        Button(
            onClick = onTry,
            enabled = !busy && selectedTargets.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "正在获取" else "尝试获取选中")
        }
        Text(
            "成功后自动保存，失败项目可重试或扫码登录。",
            style = MaterialTheme.typography.caption,
            color = MaterialTheme.colors.onSurface.copy(alpha = .6f)
        )
    }
}

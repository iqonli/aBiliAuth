// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import coil.compose.AsyncImage
import io.github.iqonli.abiliauth.data.BiliAccount
import io.github.iqonli.abiliauth.authorization.QrAuthorizationActivity

private val modes = listOf(
    "password" to "账号密码登录",
    "sms" to "短信验证码登录",
    "hd" to "HD 扫码登录",
    "web" to "WEB 扫码登录",
    "browser" to "网页登录",
    "tv" to "TV 扫码登录",
    "cookie" to "Cookie / JSON",
    "app" to "APP 凭据",
    "transfer" to "BiliPai 迁移"
)
private enum class RootRoute { ACCOUNTS, ADD, ABOUT }

@Composable
fun AuthApp(
    vm: AuthViewModel,
    browser: (Boolean) -> Unit,
    importFile: (Boolean, String) -> Unit,
    scan: (Boolean) -> Unit,
    image: (Boolean) -> Unit,
    startAdding: Boolean = false,
    suggestedMid: String = "",
    startMode: String = "",
    closeAdd: () -> Unit = {}
) {
    val context = LocalContext.current
    val dialogMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.55f
    val state by vm.accounts.collectAsState()
    val ui by vm.ui.collectAsState()
    var route by rememberSaveable { mutableStateOf(if (startAdding) RootRoute.ADD else RootRoute.ACCOUNTS) }
    var mode by rememberSaveable { mutableStateOf(startMode) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var activate by rememberSaveable { mutableStateOf(false) }
    var sorting by rememberSaveable { mutableStateOf("自定义") }
    var sortMenu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<BiliAccount?>(null) }
    var deleting by remember { mutableStateOf<BiliAccount?>(null) }
    val snackbar = remember { SnackbarHostState() }
    SideEffect { vm.activateQr = activate }
    LaunchedEffect(startMode) { if (startMode in listOf("tv", "hd", "web")) vm.prepareLogin(startMode) }

    fun openData(mid: Long? = null) {
        context.startActivity(Intent(context, AccountDataActivity::class.java).apply {
            mid?.let { putExtra("mid", it) }
        })
    }
    fun add() { vm.resetLogin(); activate = false; mode = ""; route = RootRoute.ADD }
    fun back() {
        if (route == RootRoute.ADD) {
            vm.resetLogin()
            if (mode.isNotBlank()) { mode = ""; return }
        }
        if (startAdding) closeAdd() else route = RootRoute.ACCOUNTS
    }
    BackHandler(route != RootRoute.ACCOUNTS || searching) {
        if (route == RootRoute.ACCOUNTS) { searching = false; query = "" } else back()
    }
    // Consume success once. A later recomposition or notice must not navigate again.
    LaunchedEffect(ui.saved, ui.notice, ui.error) {
        val saved = ui.saved
        val message = ui.error.ifBlank { if (!startAdding) ui.notice else "" }
        if (saved) {
            mode = ""
            if (startAdding) closeAdd() else route = RootRoute.ACCOUNTS
        }
        if (message.isNotBlank()) {
            val pending = launch { snackbar.showSnackbar(message, duration = SnackbarDuration.Indefinite) }
            kotlinx.coroutines.delay(1500)
            snackbar.currentSnackbarData?.dismiss()
            pending.cancel()
        }
        if (saved) vm.resetLogin()
        else if (message.isNotBlank()) vm.clearMessage()
    }
    Scaffold(
        modifier = Modifier.systemBarsPadding().imePadding(),
        snackbarHost = { FloatingSnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(when (route) {
                    RootRoute.ACCOUNTS -> "aBiliAuth"
                    RootRoute.ADD -> modes.find { it.first == mode }?.second ?: "添加账号"
                    RootRoute.ABOUT -> "关于"
                }) },
                backgroundColor = MaterialTheme.colors.surface,
                contentColor = MaterialTheme.colors.onSurface,
                navigationIcon = if (route != RootRoute.ACCOUNTS) {
                    { IconButton(onClick = { back() }) { Icon(Icons.Default.ArrowBack, "返回") } }
                } else null,
                actions = {
                    if (route == RootRoute.ACCOUNTS) {
                        IconButton(onClick = { searching = !searching; if (!searching) query = "" }) { Icon(Icons.Default.Search, "搜索账号") }
                        IconButton(onClick = { context.startActivity(Intent(context, QrAuthorizationActivity::class.java)) }, enabled = ui.loaded) { Icon(Icons.Default.CropFree, "扫码授权") }
                        Box {
                            var more by remember { mutableStateOf(false) }
                            IconButton(onClick = { more = true }) { Icon(Icons.Default.MoreVert, "更多") }
                            DropdownMenu(more, { more = false }) {
                                DropdownMenuItem(onClick = { more = false; openData() }) { Text("备份与恢复") }
                                DropdownMenuItem(onClick = { more = false; route = RootRoute.ABOUT }) { Text("关于") }
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (route == RootRoute.ACCOUNTS && ui.loaded) FloatingActionButton(onClick = { add() }) { Icon(Icons.Default.Add, "添加账号") }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!ui.loaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (ui.busy) CircularProgressIndicator() else OutlinedButton(onClick = { vm.load() }) { Text("重新读取账号") }
                }
            } else when (route) {
                RootRoute.ACCOUNTS -> {
                    if (searching) OutlinedTextField(
                        query, { query = it }, singleLine = true, label = { Text("昵称、备注或 UID") },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        trailingIcon = { IconButton(onClick = { query = ""; searching = false }) { Icon(Icons.Default.Close, "关闭搜索") } }
                    )
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("账号 ${state.accounts.size}", style = MaterialTheme.typography.subtitle2, modifier = Modifier.weight(1f))
                        Box {
                            TextButton(onClick = { sortMenu = true }) { Text(sorting); Icon(Icons.Default.ArrowDropDown, null) }
                            DropdownMenu(sortMenu, { sortMenu = false }) {
                                listOf("自定义", "最近使用", "添加时间", "昵称", "UID").forEach { value ->
                                    DropdownMenuItem(onClick = { sorting = value; sortMenu = false }) { Text(value) }
                                }
                            }
                        }
                    }
                    val filtered = state.accounts.filter {
                        query.isBlank() || it.displayName.contains(query, true) || it.name.contains(query, true) ||
                            it.note.contains(query, true) || it.mid.toString().contains(query)
                    }
                    val accounts = when (sorting) {
                        "最近使用" -> filtered.sortedByDescending { it.lastUsedAt }
                        "添加时间" -> filtered.sortedByDescending { it.createdAt }
                        "昵称" -> filtered.sortedBy { it.displayName }
                        "UID" -> filtered.sortedBy { it.mid }
                        else -> filtered.sortedBy { it.sortOrder }
                    }
                    if (accounts.isEmpty()) {
                        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (state.accounts.isEmpty()) "尚未添加账号" else "没有匹配的账号", style = MaterialTheme.typography.h6)
                            Spacer(Modifier.height(16.dp))
                            if (state.accounts.isEmpty()) {
                                Button(onClick = { add() }) { Text("添加账号") }
                                TextButton(onClick = { openData() }) { Text("恢复备份") }
                            } else TextButton(onClick = { query = "" }) { Text("清除搜索") }
                        }
                    } else LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                        items(accounts, key = { it.mid }) { account ->
                            AccountListRow(account, account.mid == state.activeMid, ui.busy,
                                open = { openData(account.mid) },
                                activate = { vm.activate(account.mid) },
                                edit = { editing = account }, delete = { deleting = account },
                                authorize = { context.startActivity(Intent(context, QrAuthorizationActivity::class.java).putExtra("mid", account.mid)) },
                                move = if (sorting == "自定义" && query.isBlank()) { direction -> vm.move(account.mid, direction) } else null)
                            Divider(Modifier.padding(start = 72.dp))
                        }
                    }
                }
                RootRoute.ADD -> if (mode.isBlank()) {
                    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                        item {
                            Text(
                                "以下登录方式，越靠前权限越大，优先选择前面的",
                                style = MaterialTheme.typography.body2,
                                color = MaterialTheme.colors.onSurface.copy(alpha = .68f),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                        if (suggestedMid.isNotBlank()) item {
                            Text("UID $suggestedMid", style = MaterialTheme.typography.subtitle1, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp))
                        }
                        items(modes.take(6)) { (key, title) ->
                            val description = when (key) {
                                "password", "sms" -> "获取 HD Token 和 Cookie"
                                "hd" -> "获取 HD APP Token"
                                "web" -> "获取 WEB Cookie 和刷新凭据"
                                "browser" -> "获取 WEB Cookie"
                                else -> "获取 TV APP Token"
                            }
                            val icon = when (key) {
                                "hd", "web", "tv" -> Icons.Default.QrCode
                                "browser" -> Icons.Default.Language
                                else -> Icons.Default.Login
                            }
                            ActionRow(title, description, icon) { mode = key; vm.prepareLogin(key) }
                        }
                        item { SectionLabel("已有凭据") }
                        items(modes.drop(6)) { (key, title) ->
                            ActionRow(title, icon = Icons.Default.FileDownload) { mode = key; vm.prepareLogin(key) }
                        }
                    }
                } else key(mode) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (ui.riskPhone.isNotBlank()) {
                            Text("安全验证", style = MaterialTheme.typography.h6)
                            RiskForm(vm, ui.riskPhone, ui.busy, activate)
                        } else when (mode) {
                            "tv", "hd", "web" -> {
                                if (ui.qrUrl.isNotBlank()) QrImage(ui.qrUrl)
                                Text(ui.qrStatus.ifBlank { "正在获取二维码" })
                                OutlinedButton(onClick = { vm.prepareLogin(mode) }, enabled = !ui.busy) { Text("刷新二维码") }
                            }
                            "password" -> PasswordForm(vm, ui.busy, activate)
                            "sms" -> SmsForm(vm, ui.busy, ui.smsSent, activate)
                            "browser" -> Button(onClick = { browser(activate) }, enabled = !ui.busy) { Text("打开网页登录") }
                            "cookie" -> ImportForm(vm, ui.busy, activate, importFile)
                            "app" -> AppForm(vm, ui.busy, activate, suggestedMid)
                            "transfer" -> {
                                if (ui.transferText.isNotBlank()) QrImage(ui.transferText)
                                Text("使用 BiliPai 扫描接收码")
                                Button(onClick = { scan(activate) }, enabled = !ui.busy) { Text("扫描传输码") }
                                OutlinedButton(onClick = { image(activate) }, enabled = !ui.busy) { Text("从图片识别") }
                                var raw by remember { mutableStateOf("") }
                                Field(raw, { raw = it }, "传输内容", singleLine = false)
                                TextButton(onClick = { vm.receiveTransfer(raw, activate) }, enabled = !ui.busy && raw.isNotBlank()) { Text("接收") }
                                TextButton(onClick = { vm.beginTransfer() }, enabled = !ui.busy) { Text("重新生成接收码") }
                            }
                        }
                        Divider()
                        Row(Modifier.fillMaxWidth().clickable(enabled = !ui.busy) { activate = !activate }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(activate, onCheckedChange = null, enabled = !ui.busy, modifier = Modifier.padding(12.dp))
                            Text("设为当前账号")
                        }
                    }
                }
                RootRoute.ABOUT -> Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
                    Text("aBiliAuth", style = MaterialTheme.typography.h5, modifier = Modifier.padding(horizontal = 16.dp))
                    Text(io.github.iqonli.abiliauth.BuildConfig.VERSION_NAME, modifier = Modifier.padding(16.dp))
                    SectionLabel("开源来源")
                    listOf("aBiliAuth" to "https://github.com/iqonli/aBiliAuth", "BiliPai" to "https://github.com/jay3-yy/BiliPai", "PiliPlus" to "https://github.com/bggRGjQaUbCoE/PiliPlus", "Binary Eye" to "https://github.com/markusfisch/BinaryEye").forEach { (name, url) ->
                        ActionRow(name, icon = Icons.Default.OpenInNew) { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                    }
                    Text("GPL-3.0-only", style = MaterialTheme.typography.caption, modifier = Modifier.padding(16.dp))
                }
            }
        }
    }
    deleting?.let { account ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除账号") }, text = { Text("${account.displayName}\nUID ${account.mid}") },
            confirmButton = { TextButton(onClick = { vm.remove(account.mid); deleting = null }, enabled = !ui.busy) { Text("删除") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } })
    }
    editing?.let { account ->
        var alias by remember(account.mid) { mutableStateOf(account.alias) }
        var note by remember(account.mid) { mutableStateOf(account.note) }
        AlertDialog(onDismissRequest = { editing = null }, title = { Text("编辑备注") },
            text = { DialogScrollColumn(dialogMaxHeight) {
                Field(alias, { alias = it }, "备注名称")
                Field(note, { note = it }, "说明", singleLine = false)
            } },
            confirmButton = { TextButton(onClick = { vm.rename(account.mid, alias, note); editing = null }, enabled = !ui.busy) { Text("保存") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("取消") } })
    }
}

@Composable
private fun AccountListRow(
    account: BiliAccount, current: Boolean, busy: Boolean,
    open: () -> Unit, activate: () -> Unit, edit: () -> Unit, delete: () -> Unit,
    authorize: () -> Unit, move: ((Int) -> Unit)?
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colors.onSurface.copy(alpha = .08f)), contentAlignment = Alignment.Center) {
            if (account.face.isNotBlank()) AsyncImage(account.face, null, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Default.Person, null)
        }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(account.displayName, style = MaterialTheme.typography.subtitle1, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (current) Icon(Icons.Default.CheckCircle, "当前账号", tint = MaterialTheme.colors.primary, modifier = Modifier.padding(start = 8.dp).size(16.dp))
            }
            Text("UID ${account.mid}", style = MaterialTheme.typography.caption)
            Text("WEB ${account.webState}，APP 凭据 ${account.appCredentials.size} 组", style = MaterialTheme.typography.body2, color = MaterialTheme.colors.onSurface.copy(alpha = .6f))
            if (account.note.isNotBlank()) Text(account.note, style = MaterialTheme.typography.body2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "${account.displayName} 的操作") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(onClick = { menu = false; activate() }, enabled = !busy && !current) { Text(if (current) "当前账号" else "设为当前账号") }
                DropdownMenuItem(onClick = { menu = false; authorize() }) { Text("扫码授权") }
                DropdownMenuItem(onClick = { menu = false; edit() }, enabled = !busy) { Text("编辑备注") }
                move?.let { reorder ->
                    DropdownMenuItem(onClick = { menu = false; reorder(-1) }, enabled = !busy) { Text("上移") }
                    DropdownMenuItem(onClick = { menu = false; reorder(1) }, enabled = !busy) { Text("下移") }
                }
                DropdownMenuItem(onClick = { menu = false; delete() }, enabled = !busy) { Text("删除账号", color = MaterialTheme.colors.error) }
            }
        }
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.*
import io.github.iqonli.abiliauth.ui.AppDialog
import android.os.Bundle
import android.provider.Settings
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import io.github.iqonli.abiliauth.data.CookieRecord
import io.github.iqonli.abiliauth.data.LoginCandidate
import io.github.iqonli.abiliauth.login.validateCandidate
import io.github.iqonli.abiliauth.network.*
import io.github.iqonli.abiliauth.ui.AuthTheme
import io.github.iqonli.abiliauth.ui.FloatingSnackbarHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class BrowserActivity : ComponentActivity() {
    private var view: WebView? = null
    private var popup by mutableStateOf<WebView?>(null)
    private var message by mutableStateOf("")
    private var addressInput by mutableStateOf("https://www.bilibili.com/")
    private var qqPage by mutableStateOf(false)
    private var callbackPasteAvailable by mutableStateOf(false)
    private var desktop by mutableStateOf(true)
    private var manualUa by mutableStateOf(false)
    private var ready by mutableStateOf(false)
    private var callback by mutableStateOf<String?>(null)
    private var preview by mutableStateOf<List<CookieRecord>?>(null)
    private var paste by mutableStateOf<String?>(null)
    private var cookiePromptGeneration=0
    private fun showCookiePreview(records: List<CookieRecord>) {
        cookiePromptGeneration++
        paste=null
        preview=records
    }
    private var detectionInProgress = false
    private var lastDetectionFingerprint = ""

    private val prefs get() = getSharedPreferences("browser_oauth", MODE_PRIVATE)

    private fun currentWeb(): WebView? = popup ?: view

    private fun isQqHost(raw: String): Boolean {
        val host = android.net.Uri.parse(raw).host.orEmpty().lowercase()
        return host == "qq.com" || host.endsWith(".qq.com")
    }

    private fun track(raw: String) {
        OAuthReturnPolicy.expectedState(raw)?.let { prefs.edit().putString("state", it).apply() }
    }

    private fun mobileUa() = WebSettings.getDefaultUserAgent(this)

    private var renderingHintShown=false
    private var renderingHintPending by mutableStateOf(false)
    private var renderingHintDialog: android.app.AlertDialog?=null
    private fun checkRenderingHint(url: String) {
        val uri=android.net.Uri.parse(url)
        if(!renderingHintShown && uri.scheme in listOf("http","https") && !uri.host.isNullOrBlank() && !isBiliHost(url)) {
            renderingHintShown=true
            renderingHintPending=true
        }
    }

    private fun isBiliHost(url: String): Boolean {
        val host=android.net.Uri.parse(url).host.orEmpty().lowercase()
        return host=="bilibili.com" || host.endsWith(".bilibili.com")
    }

    private fun ua(url: String): String {
        return if (manualUa) {
            if (desktop) DESKTOP_UA else mobileUa()
        } else if(isBiliHost(url)) DESKTOP_UA else mobileUa()
    }

    private fun effectiveDesktop(url: String): Boolean {
        return if(manualUa) desktop else isBiliHost(url)
    }

    private fun callbackPage(url: String): Boolean {
        val host = android.net.Uri.parse(url).host.orEmpty().lowercase()
        val qqHost = host in setOf(
            "graph.qq.com",
            "xui.ptlogin2.qq.com",
            "ui.ptlogin2.qq.com",
            "openmobile.qq.com"
        )
        return qqHost && !prefs.getString("state", null).isNullOrBlank()
    }

    private var nativeDialog: android.app.Dialog? = null
    private fun openNative(onCapture: (List<CookieRecord>) -> Unit) {
        val web=currentWeb() ?: return
        nativeDialog?.dismiss()
        val parent=web.parent as? android.view.ViewGroup ?: return
        val index=parent.indexOfChild(web)
        val params=web.layoutParams
        parent.removeView(web)
        val dialog=android.app.Dialog(this,android.R.style.Theme_Material_Light_NoActionBar)
        val layout=android.widget.LinearLayout(this).apply {orientation=android.widget.LinearLayout.VERTICAL}
        val toolbar=android.widget.LinearLayout(this)
        fun button(label: String,action: () -> Unit) {
            toolbar.addView(android.widget.Button(this).apply {text=label;setOnClickListener {action()}},android.widget.LinearLayout.LayoutParams(0,android.view.ViewGroup.LayoutParams.WRAP_CONTENT,1f))
        }
        button("返回界面") {dialog.dismiss()}
        button("返回网页") {if(web.canGoBack()) web.goBack()}
        button("刷新") {web.reload()}
        layout.addView(toolbar)
        layout.addView(web,android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
        layout.addView(android.widget.Button(this).apply {text="读取 Cookie";setOnClickListener {
            val records=capture();dialog.dismiss()
            if(records.isEmpty()) message="未读取到 Cookie" else onCapture(records)
        }})
        dialog.setContentView(layout)
        dialog.setOnDismissListener {
            (web.parent as? android.view.ViewGroup)?.removeView(web)
            if(!isFinishing && !isDestroyed) parent.addView(web,index.coerceAtMost(parent.childCount),params)
            nativeDialog=null
        }
        nativeDialog=dialog;dialog.show()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(web: WebView) {
        web.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
        web.setBackgroundColor(android.graphics.Color.WHITE)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            userAgentString = ua(web.url.orEmpty())
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
            if(android.os.Build.VERSION.SDK_INT >= 29) forceDark = WebSettings.FORCE_DARK_OFF
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, true)
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val raw = request.url.toString()
                track(raw)
                if (request.url.scheme in listOf("https", "http")) {
                    if (request.isForMainFrame && v.settings.userAgentString != ua(raw)) {
                        v.settings.userAgentString = ua(raw)
                        v.loadUrl(raw)
                        return true
                    }
                    return false
                }
                external(raw)
                return true
            }

            override fun onPageStarted(v: WebView, url: String, icon: android.graphics.Bitmap?) {
                checkRenderingHint(url)
                track(url)
                addressInput = url
                qqPage = QqPageAssist.accepts(url)
                callbackPasteAvailable = callbackPage(url)
            }

            override fun onPageFinished(v: WebView, url: String) {
                CookieManager.getInstance().flush()
                // Page CSS is left untouched; QQ assist remains an explicit action.
                val host = android.net.Uri.parse(url).host.orEmpty()
                if (host == "bilibili.com" || host.endsWith(".bilibili.com")) {
                    detectUsableCookies()
                }
            }

            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) message = "网页加载失败（${error.errorCode}）"
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                v: WebView,
                dialog: Boolean,
                userGesture: Boolean,
                result: android.os.Message
            ): Boolean {
                popup?.destroy()
                nativeDialog?.dismiss()
                val child = WebView(this@BrowserActivity)
                configure(child)
                popup = child
                (result.obj as WebView.WebViewTransport).webView = child
                result.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView) {
                if (popup === window) {
                    popup = null
                    window.destroy()
                }
            }
        }
    }

    private fun external(raw: String) {
        try {
            val target = if (raw.startsWith("intent:")) {
                Intent.parseUri(raw, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse(raw))
            }
            target.component = null
            target.selector = null
            target.addCategory(Intent.CATEGORY_BROWSABLE)
            try {
                startActivity(target)
            } catch (_: ActivityNotFoundException) {
                val fallback = target.getStringExtra("browser_fallback_url")
                if (fallback?.startsWith("https://") == true) currentWeb()?.loadUrl(fallback)
                else message = "未找到对应应用"
            }
        } catch (_: Exception) {
            message = "无法打开外部应用"
        }
    }

    private fun capture(): List<CookieRecord> {
        val urls = listOf(
            "https://www.bilibili.com/",
            "https://bilibili.com/",
            "https://passport.bilibili.com/",
            "https://passport.bilibili.com/pc/passport/snsLogin",
            "https://api.bilibili.com/",
            "https://api.bilibili.com/x/web-interface/nav"
        )
        return urls.flatMap { url ->
            CookieManager.getInstance().getCookie(url)?.let { raw ->
                parseCookieHeader(raw).map {
                    it.copy(domain = android.net.Uri.parse(url).host.orEmpty(), hostOnly = true)
                }
            }.orEmpty()
        }.distinctBy { Triple(it.name, it.domain, it.path) }
    }

    private fun detectUsableCookies() {
        if (detectionInProgress || preview!=null || paste!=null || nativeDialog!=null || renderingHintPending || renderingHintDialog!=null) return
        val records = capture()
        if (records.none { it.name == "SESSDATA" }) return
        val fingerprint = records.hashCode().toString()
        if (fingerprint == lastDetectionFingerprint) return
        lastDetectionFingerprint = fingerprint
        detectionInProgress = true
        val generation=cookiePromptGeneration
        lifecycleScope.launch {
            val usable = withContext(Dispatchers.IO) {
                runCatching {
                    validateCandidate(LoginCandidate(records, source = "网页登录"))
                }.isSuccess
            }
            detectionInProgress = false
            if (usable && !isFinishing && generation==cookiePromptGeneration && preview==null && paste==null && nativeDialog==null && !renderingHintPending && renderingHintDialog==null) showCookiePreview(records)
        }
    }

    private fun loadAddress(raw: String) {
        val value = raw.trim()
        if (value.isBlank()) {
            message = "网址不能为空"
            return
        }
        val target = when {
            value.startsWith("https://", true) || value.startsWith("http://", true) -> value
            value.any { it.isWhitespace() } -> "https://www.bing.com/search?q=" +
                URLEncoder.encode(value, StandardCharsets.UTF_8.name())
            else -> "https://$value"
        }
        val parsed = android.net.Uri.parse(target)
        if (parsed.scheme !in listOf("https", "http") || parsed.host.isNullOrBlank()) {
            message = "网址格式无效"
            return
        }
        val web = currentWeb()
        if (web == null) {
            message = "网页尚未就绪"
            return
        }
        web.settings.userAgentString = ua(target)
        web.loadUrl(target)
    }

    private fun openLoginPage() {
        val target = "https://passport.bilibili.com/login"
        currentWeb()?.let {
            it.settings.userAgentString = ua(target)
            it.loadUrl(target)
        }
    }

    private fun toggleUa() {
        val web = currentWeb() ?: return
        val currentUrl = web.url.orEmpty()
        val currentlyDesktop = effectiveDesktop(currentUrl)
        manualUa = true
        desktop = !currentlyDesktop
        web.settings.userAgentString = ua(currentUrl)
        web.reload()
    }

    private fun openCallbackSettings() {
        val intent = if (android.os.Build.VERSION.SDK_INT >= 31) {
            Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, android.net.Uri.parse("package:$packageName"))
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))
        }
        runCatching { startActivity(intent) }.onFailure { message = "无法打开链接设置" }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        callback = intent.getStringExtra("oauth_return")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderingHintShown=savedInstanceState?.getBoolean("rendering_hint_shown") ?: false
        renderingHintPending=savedInstanceState?.getBoolean("rendering_hint_pending") ?: false
        callback = intent.getStringExtra("oauth_return")
        setContent {
            AuthTheme {
                val snackbar = remember { SnackbarHostState() }
                val keyboard = LocalSoftwareKeyboardController.current
                val dialogMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.55f

                LaunchedEffect(renderingHintPending,preview,paste) {
                    if(renderingHintPending && preview==null && paste==null && renderingHintDialog==null) {
                        renderingHintDialog=android.app.AlertDialog.Builder(this@BrowserActivity)
                            .setMessage("如果遇到网页显示异常，使用顶栏的“原生显示”。")
                            .setPositiveButton("确定") {_,_ ->}
                            .create().also {dialog ->
                                dialog.setOnDismissListener {renderingHintDialog=null;renderingHintPending=false}
                                dialog.show()
                            }
                    }
                }

                BackHandler {
                    val current = currentWeb()
                    if (current?.canGoBack() == true) current.goBack()
                    else if (popup != null) {
                        popup?.destroy()
                        popup = null
                    } else finish()
                }

                LaunchedEffect(message) {
                    val text = message
                    if (text.isNotBlank()) {
                        val pending = launch {
                            snackbar.showSnackbar(text, duration = SnackbarDuration.Indefinite)
                        }
                        delay(3000)
                        snackbar.currentSnackbarData?.dismiss()
                        pending.cancel()
                        message = ""
                    }
                }

                LaunchedEffect(callback, ready) {
                    val raw = callback
                    if (raw != null && ready) {
                        try {
                            require(System.currentTimeMillis() - prefs.getLong("started", 0) < 900_000)
                            val url = OAuthReturnPolicy.validate(raw, prefs.getString("state", null))
                            // Keep the existing WebView and CookieManager session while resuming the callback.
                            currentWeb()?.loadUrl(url)
                            callback = null
                        } catch (e: Exception) {
                            message = e.message ?: "回调与本次登录不一致"
                            callback = null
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
                            title = { Text("网页登录") },
                            navigationIcon = {
                                IconButton(onClick = { finish() }) {
                                    Icon(Icons.Default.Close, "关闭")
                                }
                            },
                            actions = {
                                IconButton(onClick = { currentWeb()?.goBack() }) {
                                    Icon(Icons.Default.ArrowBack, "返回")
                                }
                                TextButton(onClick = { openNative {showCookiePreview(it)} },enabled=ready) {Text("原生显示")}
                                IconButton(onClick = { currentWeb()?.reload() }) {
                                    Icon(Icons.Default.Refresh, "刷新")
                                }
                            }
                        )
                    }
                ) { padding ->
                    Column(Modifier.fillMaxSize().padding(padding)) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { openLoginPage() }) { Text("登录页面") }
                            val activeUrl = currentWeb()?.url.orEmpty()
                            val isDesktop = effectiveDesktop(activeUrl)
                            TextButton(onClick = { toggleUa() }) {
                                Text("当前 UA：${if (isDesktop) "电脑" else "手机"}")
                            }
                            TextButton(onClick = { openCallbackSettings() }) { Text("回调链接设置") }
                        }

                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = addressInput,
                                onValueChange = { addressInput = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("网址") },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = {
                                    loadAddress(addressInput)
                                    keyboard?.hide()
                                })
                            )
                            IconButton(onClick = {
                                loadAddress(addressInput)
                                keyboard?.hide()
                            }) {
                                Icon(Icons.Default.ArrowForward, "打开网址")
                            }
                        }

                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { context ->
                                    WebView(context).apply {
                                        view = this
                                        configure(this)
                                        if (callback != null || savedInstanceState != null) {
                                            ready = true
                                            if (callback == null) loadUrl("https://passport.bilibili.com/login")
                                        } else {
                                            CookieManager.getInstance().removeAllCookies {
                                                WebStorage.getInstance().deleteAllData()
                                                clearCache(true)
                                                prefs.edit().clear().putLong("started", System.currentTimeMillis()).apply()
                                                ready = true
                                                settings.userAgentString = ua("https://www.bilibili.com/")
                                                loadUrl("https://www.bilibili.com/")
                                            }
                                        }
                                    }
                                }
                            )
                            popup?.let { child ->
                                key(child) {
                                    AndroidView(modifier = Modifier.fillMaxSize(), factory = { child })
                                }
                            }
                        }

                        if (qqPage || callbackPasteAvailable) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (qqPage) {
                                    OutlinedButton(onClick = {
                                        (popup ?: view)?.evaluateJavascript(QqPageAssist.activate) { result ->
                                            if (result != "true") message = "未找到 QQ 授权按钮"
                                        }
                                    }) { Text("QQ 授权") }
                                }
                                if (callbackPasteAvailable) {
                                    TextButton(onClick = { preview=null;cookiePromptGeneration++;paste = "" }) { Text("粘贴回调链接") }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val records = capture()
                                if (records.isEmpty()) message = "未读取到 Cookie"
                                else showCookiePreview(records)
                            },
                            enabled = ready,
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        ) {
                            Text("读取 Cookie")
                        }
                    }
                }

                paste?.let { text ->
                    AppDialog(
                        onDismissRequest = { paste = null },
                        title = { Text("QQ 回调链接") },
                        text = {
                            OutlinedTextField(
                                text,
                                { paste = it },
                                modifier = Modifier.fillMaxWidth().heightIn(min = minOf(120.dp, dialogMaxHeight * 0.8f), max = dialogMaxHeight * 0.8f),
                                maxLines = 8
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                callback = text.trim()
                                paste = null
                            }) { Text("继续登录") }
                        },
                        dismissButton = { TextButton(onClick = { paste = null }) { Text("取消") } }
                    )
                }

                preview?.let { records ->
                    AppDialog(
                        onDismissRequest = { preview = null },
                        title = { Text("Cookie ${records.size} 项") },
                        text = {
                            Column(Modifier.fillMaxWidth()) {
                                records.forEach { record ->
                                    Text("${record.name} ${record.domain}", modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                try {
                                    val file = PendingCapture.write(this@BrowserActivity, records)
                                    setResult(Activity.RESULT_OK, Intent().putExtra("capture", file))
                                    finish()
                                } catch (e: Exception) {
                                    message = e.message ?: "Cookie 保存失败"
                                }
                            }) { Text("验证并保存") }
                        },
                        dismissButton = { TextButton(onClick = { preview = null }) { Text("返回") } }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("rendering_hint_shown",renderingHintShown)
        outState.putBoolean("rendering_hint_pending",renderingHintPending)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        renderingHintDialog?.dismiss()
        nativeDialog?.dismiss()
        popup?.destroy()
        popup = null
        view?.destroy()
        view = null
        super.onDestroy()
    }
}

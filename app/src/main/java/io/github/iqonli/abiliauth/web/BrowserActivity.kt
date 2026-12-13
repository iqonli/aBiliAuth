// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.*
import android.os.Bundle
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.iqonli.abiliauth.data.CookieRecord
import io.github.iqonli.abiliauth.network.*
import io.github.iqonli.abiliauth.ui.AuthTheme

class BrowserActivity: ComponentActivity() {
    private var view: WebView?=null
    private var popup by mutableStateOf<WebView?>(null)
    private var message by mutableStateOf("")
    private var address by mutableStateOf("")
    private var desktop by mutableStateOf(true)
    private var ready by mutableStateOf(false)
    private var callback by mutableStateOf<String?>(null)
    private val prefs get()=getSharedPreferences("browser_oauth",MODE_PRIVATE)
    private fun track(raw: String) {OAuthReturnPolicy.expectedState(raw)?.let {prefs.edit().putString("state",it).apply()}}
    private fun mobileUa()=WebSettings.getDefaultUserAgent(this)
    private fun ua(url: String): String {
        val host=android.net.Uri.parse(url).host.orEmpty()
        return if(host=="qq.com" || host.endsWith(".qq.com")) mobileUa() else if(desktop) DESKTOP_UA else mobileUa()
    }
    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(web: WebView) {
        web.settings.apply {
            javaScriptEnabled=true;domStorageEnabled=true;userAgentString=mobileUa()
            useWideViewPort=true;loadWithOverviewMode=true;setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically=true;builtInZoomControls=true;displayZoomControls=false
            allowFileAccess=false;allowContentAccess=false
        }
        CookieManager.getInstance().apply {setAcceptCookie(true);setAcceptThirdPartyCookies(web,true)}
        web.webViewClient=object: WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView,request: WebResourceRequest): Boolean {
                val raw=request.url.toString();track(raw)
                if(request.url.scheme in listOf("https","http")) {
                    if(request.isForMainFrame && v.settings.userAgentString!=ua(raw)) {v.settings.userAgentString=ua(raw);v.loadUrl(raw);return true}
                    return false
                }
                external(raw);return true
            }
            override fun onPageStarted(v: WebView,url: String,icon: android.graphics.Bitmap?) {track(url);address=android.net.Uri.parse(url).let {"${it.scheme}://${it.host}${it.path.orEmpty()}"}}
            override fun onPageFinished(v: WebView,url: String) {CookieManager.getInstance().flush()}
            override fun onReceivedError(v: WebView,req: WebResourceRequest,error: WebResourceError) {if(req.isForMainFrame) message="网页加载失败"}
        }
        web.webChromeClient=object: WebChromeClient() {
            override fun onCreateWindow(v: WebView,dialog: Boolean,userGesture: Boolean,result: android.os.Message): Boolean {
                popup?.destroy()
                val child=WebView(this@BrowserActivity);configure(child);popup=child
                (result.obj as WebView.WebViewTransport).webView=child;result.sendToTarget();return true
            }
            override fun onCloseWindow(window: WebView) {if(popup===window){popup=null;window.destroy()}}
        }
    }
    private fun external(raw: String) {
        try {
            val target=if(raw.startsWith("intent:")) Intent.parseUri(raw,Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW,android.net.Uri.parse(raw))
            target.component=null;target.selector=null;target.addCategory(Intent.CATEGORY_BROWSABLE)
            try {startActivity(target)} catch(_: ActivityNotFoundException) {
                val fallback=target.getStringExtra("browser_fallback_url")
                if(fallback?.startsWith("https://")==true) (popup ?:view)?.loadUrl(fallback) else message="未找到对应应用"
            }
        } catch(_: Exception) {message="无法打开外部应用"}
    }
    private fun capture(): List<CookieRecord> {
        val urls=listOf("https://www.bilibili.com/","https://bilibili.com/","https://passport.bilibili.com/","https://passport.bilibili.com/pc/passport/snsLogin","https://api.bilibili.com/","https://api.bilibili.com/x/web-interface/nav")
        return urls.flatMap {url ->CookieManager.getInstance().getCookie(url)?.let {parseCookieHeader(it)}?.map {it.copy(domain=android.net.Uri.parse(url).host.orEmpty(),hostOnly=true)}.orEmpty()}.distinctBy {Triple(it.name,it.domain,it.path)}
    }
    override fun onNewIntent(intent: Intent) {super.onNewIntent(intent);setIntent(intent);callback=intent.getStringExtra("oauth_return")}
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        callback=intent.getStringExtra("oauth_return")
        setContent {AuthTheme {
            var preview by remember {mutableStateOf<List<CookieRecord>?>(null)}
            var paste by remember {mutableStateOf<String?>(null)}
            BackHandler {val current=popup ?:view;if(current?.canGoBack()==true) current.goBack() else if(popup!=null){popup?.destroy();popup=null}else finish()}
            LaunchedEffect(callback,ready) {val raw=callback;if(raw!=null && ready) {
                try {
                    require(System.currentTimeMillis()-prefs.getLong("started",0)<900_000)
                    val url=OAuthReturnPolicy.validate(raw,prefs.getString("state",null))
                    popup?.destroy();popup=null;view?.settings?.userAgentString=mobileUa();view?.loadUrl(url)
                    callback=null
                } catch(_: Exception) {message="回调与本次登录不一致";callback=null}
            }}
            Scaffold(modifier=Modifier.systemBarsPadding().imePadding(),topBar={TopAppBar(title={Text("网页登录")},navigationIcon={TextButton(onClick={finish()}){Text("关闭",color=MaterialTheme.colors.onPrimary)}})}) {padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    Text(address,style=MaterialTheme.typography.caption,modifier=Modifier.padding(horizontal=16.dp),maxLines=1)
                    Row {
                        TextButton(onClick={(popup ?:view)?.goBack()}){Text("返回")}
                        TextButton(onClick={(popup ?:view)?.reload()}){Text("刷新")}
                        TextButton(onClick={popup?.destroy();popup=null;view?.loadUrl("https://passport.bilibili.com/login")}){Text("登录页")}
                        TextButton(onClick={desktop=!desktop;val current=popup ?:view;current?.settings?.userAgentString=if(desktop) DESKTOP_UA else mobileUa();current?.reload()}){Text(if(desktop) "桌面" else "移动")}
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        AndroidView(modifier=Modifier.fillMaxSize(),factory={context ->WebView(context).apply {
                            view=this;configure(this)
                            if(callback!=null || savedInstanceState!=null) {ready=true;if(callback==null) loadUrl("https://passport.bilibili.com/login")}
                            else CookieManager.getInstance().removeAllCookies {
                                WebStorage.getInstance().deleteAllData();clearCache(true)
                                prefs.edit().clear().putLong("started",System.currentTimeMillis()).apply()
                                ready=true;settings.userAgentString=DESKTOP_UA;loadUrl("https://www.bilibili.com/")
                            }
                        }})
                        popup?.let {child ->key(child) {AndroidView(modifier=Modifier.fillMaxSize(),factory={child})}}
                    }
                    if(message.isNotBlank()) Text(message,modifier=Modifier.padding(horizontal=16.dp))
                    Row {
                        TextButton(onClick={startActivity(Intent(if(android.os.Build.VERSION.SDK_INT>=31) android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS else android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName")))}){Text("接收 QQ 回调")}
                        TextButton(onClick={paste=""}){Text("粘贴回调")}
                    }
                    Button(onClick={val records=capture();if(records.isEmpty()) message="未读取到 Cookie" else preview=records},enabled=ready,modifier=Modifier.fillMaxWidth().padding(16.dp)){Text("读取 Cookie")}
                }
            }
            paste?.let {text ->AlertDialog(onDismissRequest={paste=null},title={Text("QQ 回调链接")},text={OutlinedTextField(text,{paste=it},modifier=Modifier.heightIn(max=260.dp))},confirmButton={TextButton(onClick={callback=text;paste=null}){Text("继续登录")}},dismissButton={TextButton(onClick={paste=null}){Text("取消")}})}
            preview?.let {records ->AlertDialog(onDismissRequest={preview=null},title={Text("Cookie ${records.size} 项")},text={Column(Modifier.heightIn(max=260.dp).verticalScroll(rememberScrollState())){records.forEach {Text("${it.name} ${it.domain}")}}},confirmButton={TextButton(onClick={
                try {val file=PendingCapture.write(this@BrowserActivity,records);setResult(Activity.RESULT_OK,Intent().putExtra("capture",file));finish()}
                catch(_: Exception) {message="Cookie 保存失败"}
            }){Text("保存账号")}},dismissButton={TextButton(onClick={preview=null}){Text("返回")}})}
        }}
    }
    override fun onDestroy() {popup?.destroy();popup=null;view?.destroy();view=null;super.onDestroy()}
}

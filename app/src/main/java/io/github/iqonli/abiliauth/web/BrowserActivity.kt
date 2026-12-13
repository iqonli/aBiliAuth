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
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class BrowserActivity: ComponentActivity() {
    private var view: WebView?=null
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Login sessions are serialized by this single, non-exported Activity.
        setContent { AuthTheme {
            var ready by remember { mutableStateOf(false) }
            var progress by remember { mutableStateOf(0) }
            var address by remember { mutableStateOf("https://www.bilibili.com/") }
            var desktop by remember { mutableStateOf(true) }
            var preview by remember { mutableStateOf<List<CookieRecord>?>(null) }
            var message by remember { mutableStateOf("") }
            BackHandler { if(view?.canGoBack()==true) view?.goBack() else finish() }
            Scaffold(topBar={ TopAppBar(title={ Text("网页登录") },navigationIcon={ TextButton(onClick={finish()}) { Text("关闭",color=MaterialTheme.colors.onPrimary) } }) }) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).systemBarsPadding()) {
                    Text(address,style=MaterialTheme.typography.caption,modifier=Modifier.padding(horizontal=16.dp,vertical=4.dp),maxLines=1)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                        TextButton(onClick={view?.goBack()},enabled=ready) { Text("返回") }
                        TextButton(onClick={view?.reload()},enabled=ready) { Text("刷新") }
                        TextButton(onClick={view?.loadUrl("https://passport.bilibili.com/login")},enabled=ready) { Text("登录页") }
                        TextButton(onClick={ desktop=!desktop;view?.settings?.userAgentString=if(desktop) DESKTOP_UA else WebSettings.getDefaultUserAgent(this@BrowserActivity);view?.reload() },enabled=ready) { Text(if(desktop) "桌面" else "移动") }
                    }
                    if(progress<100 || !ready) LinearProgressIndicator(Modifier.fillMaxWidth())
                    AndroidView(modifier=Modifier.weight(1f),factory={ context -> WebView(context).apply {
                        view=this
                        settings.javaScriptEnabled=true;settings.domStorageEnabled=true
                        settings.userAgentString=DESKTOP_UA;settings.useWideViewPort=true;settings.loadWithOverviewMode=true
                        settings.setSupportMultipleWindows(true);settings.javaScriptCanOpenWindowsAutomatically=true
                        settings.builtInZoomControls=true;settings.displayZoomControls=false
                        settings.allowFileAccess=false;settings.allowContentAccess=false
                        webViewClient=object: WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView,request: WebResourceRequest): Boolean {
                                if(request.url.scheme in listOf("https","http")) return false
                                openExternal(request.url.toString());return true
                            }
                            override fun onPageFinished(view: WebView,url: String) { address=url }
                            override fun onReceivedError(view: WebView,request: WebResourceRequest,error: WebResourceError) { if(request.isForMainFrame) message="网页加载失败" }
                        }
                        webChromeClient=object: WebChromeClient() {
                            override fun onCreateWindow(web: WebView,dialog: Boolean,userGesture: Boolean,result: android.os.Message): Boolean {
                                val popup=WebView(this@BrowserActivity)
                                popup.webViewClient=object: WebViewClient() {
                                    override fun shouldOverrideUrlLoading(v: WebView,request: WebResourceRequest): Boolean {
                                        val url=request.url
                                        if(url.scheme in listOf("https","http")) view?.loadUrl(url.toString()) else openExternal(url.toString())
                                        v.post {v.destroy()};return true
                                    }
                                }
                                (result.obj as WebView.WebViewTransport).webView=popup;result.sendToTarget();return true
                            }
                            override fun onProgressChanged(view: WebView,value: Int) { progress=value } }
                        val cookies=CookieManager.getInstance();cookies.setAcceptCookie(true)
                        cookies.removeAllCookies {
                            WebStorage.getInstance().deleteAllData();clearCache(true);clearHistory()
                            cookies.flush();ready=true;loadUrl("https://www.bilibili.com/")
                        }
                    } })
                    if(message.isNotEmpty()) Text(message,modifier=Modifier.padding(16.dp),color=MaterialTheme.colors.error)
                    Button(onClick={
                        val urls=listOf("https://www.bilibili.com/","https://bilibili.com/","https://passport.bilibili.com/","https://passport.bilibili.com/x/passport-login/","https://api.bilibili.com/","https://api.bilibili.com/x/web-interface/nav")
                        val records=urls.flatMap { url ->
                            val host=android.net.Uri.parse(url).host.orEmpty()
                            CookieManager.getInstance().getCookie(url)?.let { parseCookieHeader(it) }?.map {
                                it.copy(domain=host,hostOnly=true,path="/")
                            }.orEmpty()
                        }.distinctBy { Triple(it.name,it.domain,it.path) }
                        preview=records;message=if(records.isEmpty()) "未读取到 Cookie" else ""
                    },enabled=ready,modifier=Modifier.fillMaxWidth().padding(16.dp)) { Text("读取 Cookie") }
                }
            }
            preview?.takeIf { it.isNotEmpty() }?.let { cookies ->
                AlertDialog(onDismissRequest={preview=null},title={Text("Cookie ${cookies.size} 项")},text={Column(Modifier.heightIn(max=300.dp).verticalScroll(rememberScrollState())) { cookies.forEach { Text("${it.name}  ${it.domain}",style=MaterialTheme.typography.body2) } }},
                    confirmButton={TextButton(onClick={
                        val name=PendingCapture.write(this@BrowserActivity,cookies)
                        setResult(Activity.RESULT_OK,Intent().putExtra("capture",name));finish()
                    }) { Text("保存账号") }},dismissButton={TextButton(onClick={
                        val clipboard=getSystemService(ClipboardManager::class.java)
                        val clip=ClipData.newPlainText("Cookie",cookies.filter { it.domain=="api.bilibili.com" }.joinToString("; ") { "${it.name}=${it.value}" })
                        clip.description.extras=android.os.PersistableBundle().apply {putBoolean("android.content.extra.IS_SENSITIVE",true)}
                        clipboard.setPrimaryClip(clip)
                        message="已复制"
                    }) { Text("复制") }})
            }
        } }
    }
    private fun openExternal(raw: String) {
        try {
            val target=if(raw.startsWith("intent:")) Intent.parseUri(raw,Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW,android.net.Uri.parse(raw))
            target.addCategory(Intent.CATEGORY_BROWSABLE);target.component=null;target.selector=null
            try {startActivity(target)} catch(e: android.content.ActivityNotFoundException) {
                val fallback=target.getStringExtra("browser_fallback_url")
                if(fallback?.startsWith("https://")==true) view?.loadUrl(fallback)
                else android.widget.Toast.makeText(this,"未找到可打开的应用",android.widget.Toast.LENGTH_SHORT).show()
            }
        } catch(_: Exception) {android.widget.Toast.makeText(this,"无法打开外部应用",android.widget.Toast.LENGTH_SHORT).show()}
    }
    override fun onDestroy() { view?.stopLoading();view?.destroy();view=null;super.onDestroy() }
}

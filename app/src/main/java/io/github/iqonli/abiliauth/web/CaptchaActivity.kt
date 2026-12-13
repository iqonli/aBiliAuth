// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import io.github.iqonli.abiliauth.network.LoginHttp
import io.github.iqonli.abiliauth.ui.AuthTheme
import kotlinx.coroutines.*
import okhttp3.Request
import org.json.JSONObject

class CaptchaActivity: ComponentActivity() {
    private var view: WebView?=null
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val gt=intent.getStringExtra("gt").orEmpty();val challenge=intent.getStringExtra("challenge").orEmpty()
        if(gt.isBlank() || challenge.isBlank()) { finish();return }
        setContent { AuthTheme {
            var config by remember { mutableStateOf<String?>(null) }
            var error by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                try { config=withContext(Dispatchers.IO) {
                    val u=okhttp3.HttpUrl.Builder().scheme("https").host("api.geetest.com").addPathSegment("gettype.php").addQueryParameter("gt",gt).build()
                    LoginHttp().client.newCall(Request.Builder().url(u).build()).execute().use { response ->
                        check(response.isSuccessful)
                        val root=JSONObject(response.body!!.string().trim().removePrefix("(").removeSuffix(")"))
                        check(root.optString("status")=="success")
                        root.getJSONObject("data").apply {
                            put("gt",gt);put("challenge",challenge);put("offline",false);put("new_captcha",true);put("product","bind");put("width","100%");put("https",true);put("protocol","https://")
                        }.toString()
                    }
                } } catch(e: CancellationException) { throw e } catch(_: Exception) { error="验证码加载失败" }
            }
            Scaffold(topBar = {
                TopAppBar(
                    title = { Text("安全验证") },
                    navigationIcon = {
                        TextButton(onClick = { finish() }) {
                            Text("取消", color = MaterialTheme.colors.onPrimary)
                        }
                    }
                )
            }) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).systemBarsPadding()) {
                    if(error.isNotEmpty()) Text(error)
                    if(config==null && error.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                    config?.let { c -> AndroidView(modifier=Modifier.fillMaxSize(),factory={ context -> WebView(context).apply {
                        view=this;settings.javaScriptEnabled=true;settings.domStorageEnabled=true
                        settings.allowFileAccess=false;settings.allowContentAccess=false
                        addJavascriptInterface(object {
                            @JavascriptInterface fun success(validate: String,seccode: String,challenge: String) { runOnUiThread {
                                if(validate.isNotBlank() && seccode.isNotBlank() && challenge.isNotBlank()) {
                                    setResult(Activity.RESULT_OK,Intent().putExtra("validate",validate).putExtra("seccode",seccode).putExtra("challenge",challenge));finish()
                                }
                            } }
                            @JavascriptInterface fun fail() { runOnUiThread { error="验证失败" } }
                            @JavascriptInterface fun close() { runOnUiThread { finish() } }
                        },"AuthCaptcha")
                        webViewClient=object: WebViewClient() { override fun shouldOverrideUrlLoading(view: WebView,request: WebResourceRequest)=true }
                        loadDataWithBaseURL("https://passport.bilibili.com/",html(c),"text/html","UTF-8",null)
                    } }) }
                }
            }
        } }
    }
    private fun html(config: String)="""<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>body{font-family:sans-serif;padding:16px}</style></head><body><div id="status">加载中</div><script src="https://static.geetest.com/static/js/fullpage.0.0.0.js"></script><script>
        var config=$config;
        var captcha=window.Geetest(config).onReady(function(){document.getElementById('status').innerText='';captcha.verify();}).onSuccess(function(){var r=captcha.getValidate();if(r){AuthCaptcha.success(r.geetest_validate,r.geetest_seccode,r.geetest_challenge||config.challenge);}}).onError(function(){AuthCaptcha.fail();}).onClose(function(){AuthCaptcha.close();});
        </script></body></html>"""
    override fun onDestroy() { view?.removeJavascriptInterface("AuthCaptcha");view?.destroy();view=null;super.onDestroy() }
}

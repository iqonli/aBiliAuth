// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth

import android.app.Activity
import android.content.*
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.github.iqonli.abiliauth.data.CookieRecord
import io.github.iqonli.abiliauth.login.CaptchaAnswer
import io.github.iqonli.abiliauth.ui.*
import io.github.iqonli.abiliauth.web.*
import kotlinx.coroutines.*
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

class MainActivity: ComponentActivity() {
    private val vm: AuthViewModel by viewModels()
    private var activate=false
    private var importPlatform="android_hd"
    private val browser=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if(result.resultCode==Activity.RESULT_OK) {
            val name=result.data?.getStringExtra("capture").orEmpty()
            if(Regex("browser-[a-f0-9-]+\\.enc").matches(name)) {
                lifecycleScope.launch {
                    try {
                        val cookies=withContext(Dispatchers.IO) {
                            PendingCapture.read(this@MainActivity,name)
                        }
                        vm.capture(cookies,activate)
                    } catch(_: Exception) { vm.message("Cookie 读取失败") }
                }
            }
        }
    }
    private val captcha=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if(result.resultCode==Activity.RESULT_OK) {
            val data=result.data
            vm.captchaCompleted(CaptchaAnswer(data?.getStringExtra("challenge").orEmpty(),data?.getStringExtra("validate").orEmpty(),data?.getStringExtra("seccode").orEmpty()))
        } else vm.captchaCancelled()
    }
    private val scanner=registerForActivityResult(ScanContract()) { result -> result.contents?.let { vm.receiveTransfer(it,activate) } }
    private val textFile=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) lifecycleScope.launch {
            try { val text=withContext(Dispatchers.IO) { contentResolver.openInputStream(uri)!!.use { input ->
                val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
                while(true) { val count=input.read(buffer);if(count<0) break;require(out.size()+count<=2_000_000);out.write(buffer,0,count) };out.toByteArray().decodeToString()
            } };vm.importText(text,activate,importPlatform) } catch(_: Exception) { vm.message("文件读取失败") }
        }
    }
    private val qrImage=registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null) lifecycleScope.launch {
            try { val raw=withContext(Dispatchers.IO) {
                val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it,null,options) }
                options.inSampleSize=(maxOf(options.outWidth,options.outHeight)/1600).coerceAtLeast(1);options.inJustDecodeBounds=false
                val bitmap=contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it,null,options) } ?: error("图片无效")
                val pixels=IntArray(bitmap.width*bitmap.height);bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
                try { MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(bitmap.width,bitmap.height,pixels)))).text } finally { bitmap.recycle() }
            };vm.receiveTransfer(raw,activate) } catch(_: Exception) { vm.message("未识别到二维码") }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("activate",activate);outState.putString("importPlatform",importPlatform);super.onSaveInstanceState(outState)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activate=savedInstanceState?.getBoolean("activate") ?: false
        importPlatform=savedInstanceState?.getString("importPlatform") ?: "android_hd"
        // Remove abandoned browser captures, never retained as backups.
        cacheDir.listFiles()?.filter { it.name.startsWith("browser-") && System.currentTimeMillis()-it.lastModified()>3_600_000 }?.forEach { it.delete() }
        setContent { AuthTheme {
            val ui by vm.ui.collectAsState()
            LaunchedEffect(ui.captcha) { ui.captcha?.takeIf { !vm.captchaInFlight }?.let { vm.captchaInFlight=true;captcha.launch(Intent(this@MainActivity,CaptchaActivity::class.java).putExtra("gt",it.gt).putExtra("challenge",it.challenge)) } }
            AuthApp(vm,
                browser={ a -> activate=a;browser.launch(Intent(this@MainActivity,BrowserActivity::class.java)) },
                importFile={ a,p -> activate=a;importPlatform=p;textFile.launch(arrayOf("application/json","text/*","application/octet-stream")) },
                scan={ a -> activate=a;scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("").setBeepEnabled(false).setOrientationLocked(false)) },
                image={ a -> activate=a;qrImage.launch("image/*") })
        } }
    }
}

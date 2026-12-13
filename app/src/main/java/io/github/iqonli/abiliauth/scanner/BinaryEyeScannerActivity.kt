// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.scanner

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import io.github.iqonli.abiliauth.ui.AuthTheme
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class BinaryEyeScannerActivity: ComponentActivity() {
    private val executor=Executors.newSingleThreadExecutor()
    private val completed=AtomicBoolean(false)
    private var provider: ProcessCameraProvider?=null
    private var camera by mutableStateOf<Camera?>(null)
    private var allowed by mutableStateOf(false)
    private var error by mutableStateOf("")
    private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed=it;if(!it) error="未获得相机权限"
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        allowed=ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED
        if(!allowed) permission.launch(Manifest.permission.CAMERA)
        setContent {AuthTheme {
            var torch by remember {mutableStateOf(false)}
            var zoom by remember {mutableStateOf(1f)}
            var maximum by remember {mutableStateOf(1f)}
            LaunchedEffect(camera) {maximum=camera?.cameraInfo?.zoomState?.value?.maxZoomRatio?.coerceAtMost(10f) ?: 1f}
            Scaffold(modifier=Modifier.systemBarsPadding(),topBar={TopAppBar(title={Text("扫码")},navigationIcon={TextButton(onClick={finish()}){Text("取消",color=MaterialTheme.colors.onPrimary)}})}) {padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    if(error.isNotBlank()) Text(error,modifier=Modifier.padding(16.dp))
                    if(allowed) AndroidView(modifier=Modifier.weight(1f).fillMaxWidth(),factory={context ->
                        PreviewView(context).also {startCamera(it)}
                    }) else Button(onClick={permission.launch(Manifest.permission.CAMERA)}){Text("允许使用相机")}
                    Row(Modifier.fillMaxWidth().padding(16.dp)) {
                        TextButton(onClick={torch=!torch;camera?.cameraControl?.enableTorch(torch)}){Text(if(torch) "关闭补光" else "补光")}
                        Slider(zoom,{value ->zoom=value;camera?.cameraControl?.setZoomRatio(value.coerceAtMost(maximum))},valueRange=1f..maximum.coerceAtLeast(1.01f),enabled=maximum>1f,modifier=Modifier.weight(1f))
                    }
                }
            }
        }}
    }
    private fun startCamera(view: PreviewView) {
        val future=ProcessCameraProvider.getInstance(this)
        future.addListener({
            if(isFinishing || isDestroyed) return@addListener
            try {
                val p=future.get();provider=p
                val preview=Preview.Builder().build().also {it.setSurfaceProvider(view.surfaceProvider)}
                val analysis=ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                val decoder=BinaryEyeDecoder()
                analysis.setAnalyzer(executor) {image ->
                    if(completed.get()) {image.close();return@setAnalyzer}
                    try {
                        val text=decoder.analyzeImage(image)
                        if(!text.isNullOrBlank() && completed.compareAndSet(false,true)) runOnUiThread {
                            setResult(Activity.RESULT_OK,Intent().putExtra("SCAN_RESULT",text));finish()
                        }
                    } catch(_: Exception) { /* Frame was closed by the decoder. The next frame can still be read. */ }
                }
                p.unbindAll()
                camera=p.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,preview,analysis)
            } catch(_: Exception) {error="相机启动失败"}
        },ContextCompat.getMainExecutor(this))
    }
    override fun onDestroy() {provider?.unbindAll();executor.shutdown();super.onDestroy()}
}

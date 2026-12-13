// SPDX-License-Identifier: MIT
// Copyright (c) Markus Fisch
// Adapted from BinaryEye CameraActivity.analyzeImage, commit f04caa75ec682974d32dbd5c24215121a9a35fea.
// Modifications: full-frame QR-only decoding and a bitmap entry point for aBiliAuth.
package io.github.iqonli.abiliauth.scanner

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.camera.core.ImageProxy
import de.markusfisch.android.zxingcpp.ZxingCpp

internal class BinaryEyeDecoder {
    private var useLocalAverage=false
    private val readerOptions=ZxingCpp.ReaderOptions(
        formats=setOf(ZxingCpp.BarcodeFormat.QR_CODE),tryHarder=true,tryRotate=true,
        tryInvert=true,tryDownscale=true,maxNumberOfSymbols=1,textMode=ZxingCpp.TextMode.PLAIN)
    fun analyzeImage(image: ImageProxy): String? {
        try {
            useLocalAverage=useLocalAverage xor true
            val yPlane=image.planes[0]
            val results=ZxingCpp.readYBuffer(yPlane.buffer,yPlane.rowStride,image.cropRect,
                image.imageInfo.rotationDegrees,readerOptions.apply {
                    binarizer=if(useLocalAverage) ZxingCpp.Binarizer.LOCAL_AVERAGE else ZxingCpp.Binarizer.GLOBAL_HISTOGRAM
                }).orEmpty()
            return results.firstOrNull()?.text
        } finally {image.close()}
    }
    companion object {
        fun decodeBitmap(bitmap: Bitmap): String = ZxingCpp.readBitmap(bitmap,Rect(0,0,bitmap.width,bitmap.height),
            options=ZxingCpp.ReaderOptions(formats=setOf(ZxingCpp.BarcodeFormat.QR_CODE),tryHarder=true,
                tryRotate=true,tryInvert=true,tryDownscale=true,textMode=ZxingCpp.TextMode.PLAIN))
            ?.firstOrNull()?.text ?: throw IllegalArgumentException("未识别到二维码")
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.scanner
import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
data class ScanResult(val contents: String?)
class ScanContract: ActivityResultContract<Unit,ScanResult>() {
    override fun createIntent(context: Context,input: Unit)=Intent(context,BinaryEyeScannerActivity::class.java)
    override fun parseResult(resultCode: Int,intent: Intent?)=ScanResult(if(resultCode==Activity.RESULT_OK) intent?.getStringExtra("SCAN_RESULT") else null)
}

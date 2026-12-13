// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.web
import android.app.Activity
import android.content.Intent
import android.os.Bundle
class OAuthReturnActivity: Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raw=intent.dataString ?: intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val prefs=getSharedPreferences("browser_oauth",MODE_PRIVATE)
        try {
            require(System.currentTimeMillis()-prefs.getLong("started",0)<900_000)
            val callback=OAuthReturnPolicy.validate(raw,prefs.getString("state",null))
            startActivity(Intent(this,BrowserActivity::class.java).putExtra("oauth_return",callback).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch(_: Exception) {android.widget.Toast.makeText(this,"没有匹配的 QQ 登录会话",android.widget.Toast.LENGTH_SHORT).show()}
        finish()
    }
}

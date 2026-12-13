// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth

import android.app.Application
import android.webkit.WebView
import io.github.iqonli.abiliauth.data.*

class AuthApplication : Application() {
    val accounts by lazy { AccountRepository(EncryptedAccountFile(this)) }
    override fun onCreate() {
        super.onCreate()
        val process = getProcessName()
        if (process.endsWith(":browser")) WebView.setDataDirectorySuffix("login_browser")
        if (process.endsWith(":captcha")) WebView.setDataDirectorySuffix("captcha")
    }
}

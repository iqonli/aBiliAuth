// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.data
object CredentialSelection {
    fun choose(account: BiliAccount,now: Long=System.currentTimeMillis()): AppCredential? {
        val valid=account.appCredentials.filter {it.accessToken.isNotBlank() && it.state!="已失效" && (it.expiresAt==null || it.expiresAt>now)}
        return valid.find {it.credentialId==account.defaultAppCredentialId} ?: valid.sortedWith(compareByDescending<AppCredential> {it.state=="已验证"}.thenByDescending {it.updatedAt}).firstOrNull()
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.web

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.iqonli.abiliauth.data.CookieRecord
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Cross-process result transport without sending credentials through Intent extras. */
object PendingCapture {
    private fun key(): SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply {load(null)}
        return (store.getKey("abiliauth.capture",null) as? SecretKey) ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("abiliauth.capture",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());generateKey()
        }
    }
    fun write(context: Context,cookies: List<CookieRecord>): String {
        val name="browser-${UUID.randomUUID()}.enc"
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.ENCRYPT_MODE,key())}
        val raw=Json.encodeToString(ListSerializer(CookieRecord.serializer()),cookies).toByteArray()
        File(context.cacheDir,name).writeBytes(cipher.iv+cipher.doFinal(raw))
        return name
    }
    fun read(context: Context,name: String): List<CookieRecord> {
        require(Regex("browser-[a-f0-9-]+\\.enc").matches(name))
        val file=File(context.cacheDir,name)
        try {
            require(file.length() in 29..2_000_000)
            val raw=file.readBytes()
            val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,raw.copyOfRange(0,12)))}
            return Json.decodeFromString(ListSerializer(CookieRecord.serializer()),cipher.doFinal(raw.copyOfRange(12,raw.size)).decodeToString())
        } finally { file.delete() }
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class StorageException : Exception("账号数据读取失败")
/** Compatibility reader for pre-0.2.2 installs. Current writes use PlainAccountFile. */
class EncryptedAccountFile(context: Context) : AccountPersistence {
    private val file = AtomicFile(File(context.filesDir, "accounts.v1.enc"))
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("abiliauth.accounts.v1", null) as? SecretKey)?.let { return it }
        check(!file.baseFile.exists()) { "账号密钥不可用" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("abiliauth.accounts.v1", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    override fun read(): AccountState {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return AccountState()
        try {
            val raw = file.openRead().use { it.readBytes() }
            require(raw.size >= 30 && raw[0] == 1.toByte())
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128,raw.copyOfRange(1,13)))
            val state = json.decodeFromString<AccountState>(cipher.doFinal(raw.copyOfRange(13,raw.size)).decodeToString())
            require(state.version == 1 && state.accounts.map { it.mid }.distinct().size == state.accounts.size)
            require(state.accounts.all { it.mid > 0 })
            require(state.activeMid == null || state.accounts.any { it.mid == state.activeMid })
            return state
        } catch (_: Exception) { throw StorageException() }
    }
    override fun write(state: AccountState) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
        val encrypted = cipher.doFinal(json.encodeToString(AccountState.serializer(),state).toByteArray())
        val stream = file.startWrite()
        try { stream.write(byteArrayOf(1) + cipher.iv + encrypted); file.finishWrite(stream) }
        catch (e: Exception) { file.failWrite(stream); throw e }
    }
}

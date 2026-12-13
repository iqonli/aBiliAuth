// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.data

import android.content.Context
import android.util.AtomicFile
import java.io.File

/** Plain JSON persistence; the legacy reader is used only for one-time migration. */
class PlainAccountFile(private val context: Context): AccountPersistence {
    private val file=AtomicFile(File(context.filesDir,"accounts.v2.json"))
    override fun read(): AccountState {
        try {
            if(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists()) {
                val old=EncryptedAccountFile(context).read()
                write(old)
                return old
            }
            val state=file.openRead().use {BackupCodec.json.decodeFromString(AccountState.serializer(),it.readBytes().decodeToString())}
            require(state.version==1)
            require(state.accounts.all {it.mid>0} && state.accounts.map {it.mid}.distinct().size==state.accounts.size)
            require(state.activeMid==null || state.accounts.any {it.mid==state.activeMid})
            return state
        } catch(_: Exception) {throw StorageException()}
    }
    override fun write(state: AccountState) {
        val bytes=BackupCodec.json.encodeToString(AccountState.serializer(),state).toByteArray()
        val stream=file.startWrite()
        try {stream.write(bytes);file.finishWrite(stream)} catch(e: Exception) {file.failWrite(stream);throw e}
    }
}

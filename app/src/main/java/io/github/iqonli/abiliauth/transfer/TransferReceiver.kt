// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.transfer

import android.util.Base64
import io.github.iqonli.abiliauth.login.CredentialImport
import io.github.iqonli.abiliauth.data.LoginCandidate
import kotlinx.serialization.json.Json
import java.security.*
import java.util.UUID

class TransferReceiver {
    private val keys=KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    val request=BiliPaiTransferRequest(transferId=UUID.randomUUID().toString(),receiverDeviceId=b64(MessageDigest.getInstance("SHA-256").digest(keys.public.encoded)),receiverPublicKey=b64(keys.public.encoded),expiresAt=System.currentTimeMillis()+600_000)
    val requestText get()=BiliPaiTransferCodec.encodeRequest(request)
    private val chunks=mutableMapOf<Int,BiliPaiTransferChunk>()
    val progress get()=if(chunks.isEmpty()) "" else "已接收 ${chunks.size}/${chunks.values.first().total}"
    fun offer(raw: String): LoginCandidate? {
        check(System.currentTimeMillis()<request.expiresAt) { "传输请求已过期" }
        val chunk=BiliPaiTransferChunks.parse(raw)
        val envelopeText=if(chunk!=null) {
            require(chunk.transferId==request.transferId) { "传输会话不匹配" }
            require(chunks.isEmpty() || chunks.values.first().total==chunk.total) { "传输分块不一致" }
            require(chunks[chunk.index]==null || chunks[chunk.index]==chunk) { "传输分块冲突" }
            chunks[chunk.index]=chunk
            BiliPaiTransferChunks.join(chunks.values) ?: return null
        } else raw
        val envelope=BiliPaiTransferCodec.decodeEnvelope(envelopeText)
        require(envelope.expiresAt==request.expiresAt) { "传输期限不匹配" }
        val payload=BiliPaiTransferCrypto.decryptPayload(keys.private,request,envelope)
        require(payload.version==2 && !payload.contentOnly) { "传输内容不含账号" }
        return CredentialImport.parse(Json.encodeToString(BiliPaiSessionBundle.serializer(),payload.session)).single()
    }
    private fun b64(bytes: ByteArray)=Base64.encodeToString(bytes,Base64.NO_WRAP or Base64.URL_SAFE)
}

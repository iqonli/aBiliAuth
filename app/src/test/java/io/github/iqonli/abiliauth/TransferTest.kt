// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth

import io.github.iqonli.abiliauth.transfer.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.KeyPairGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],manifest=Config.NONE)
class TransferTest {
    @Test fun encryptedPayloadAndChunkRoundTrip() {
        val receiver=TransferReceiver()
        val request=BiliPaiTransferCodec.decodeRequest(receiver.requestText)
        val sender=KeyPairGenerator.getInstance("RSA").apply {initialize(2048)}.generateKeyPair()
        val payload=BiliPaiTransferPayload(session=BiliPaiSessionBundle(1,"session",accessToken="token"))
        val envelope=BiliPaiTransferCrypto.encryptPayload(sender,"sender",request,payload)
        val wire=BiliPaiTransferCodec.encodeEnvelope(envelope)
        val chunks=BiliPaiTransferChunks.split(request.transferId,wire)
        var result: io.github.iqonli.abiliauth.data.LoginCandidate?=null
        chunks.reversed().forEach {result=receiver.offer(it)}
        assertEquals(1L,result?.mid);assertEquals("token",result?.apps?.single()?.accessToken)
    }
    @Test fun conflictingChunkRejected() {
        val r=TransferReceiver();val c="bilipai://transfer/chunk?id=${r.request.transferId}&i=0&n=2&d=abc"
        assertNull(r.offer(c));assertTrue(runCatching {r.offer(c.replace("abc","def"))}.isFailure)
    }
    @Test fun oldAccountStateDefaultsRemainReadable() {
        val state=kotlinx.serialization.json.Json.decodeFromString<io.github.iqonli.abiliauth.data.AccountState>("""{"accounts":[{"mid":1}],"activeMid":1}""")
        assertEquals("",state.accounts.single().alias)
    }
}

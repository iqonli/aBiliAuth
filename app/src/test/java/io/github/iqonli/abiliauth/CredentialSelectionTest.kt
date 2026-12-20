// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth
import io.github.iqonli.abiliauth.data.*
import io.github.iqonli.abiliauth.network.*
import org.junit.Assert.*
import org.junit.Test
class CredentialSelectionTest {
    @Test fun explicitDefaultWins() {
        val old=AppCredential("tv","old",updatedAt=1)
        val fresh=AppCredential("android_hd","new",updatedAt=2)
        val account=BiliAccount(1,appCredentials=listOf(old,fresh),defaultAppCredentialId=old.credentialId)
        assertEquals(old,CredentialSelection.choose(account,0))
    }
    @Test fun expiredDefaultFallsBack() {
        val expired=AppCredential("tv","old",expiresAt=1)
        val valid=AppCredential("tv","new")
        assertEquals(valid,CredentialSelection.choose(BiliAccount(1,appCredentials=listOf(expired,valid),defaultAppCredentialId=expired.credentialId),100))
    }
    @Test fun excludesInvalidTokens() {
        assertNull(CredentialSelection.choose(BiliAccount(1,appCredentials=listOf(AppCredential("tv","token",state="已失效")))))
    }

@Test fun malformedCredentialUidResponseIsNotClassifiedAsRejectedToken() {
        val error = try {
            validateCredentialMid(0, 123L)
            fail("Expected LoginFailure")
            return
        } catch (e: LoginFailure) {
            e
        }
        assertFalse(error is AppCredentialRejected)
        assertEquals("Token 验证响应缺少有效 UID", error.message)
    }

    @Test fun mismatchedCredentialUidIsRejectedAndRemainsLoginFailure() {
        val error = try {
            validateCredentialMid(456L, 123L)
            fail("Expected AppCredentialRejected")
            return
        } catch (e: AppCredentialRejected) {
            e
        }
        assertTrue(error is LoginFailure)
        assertEquals("Token UID 不一致", error.message)
    }

    @Test fun validCredentialUidIsReturned() {
        assertEquals(123L, validateCredentialMid(123L, 123L))
        assertEquals(123L, validateCredentialMid(123L, null))
    }
}

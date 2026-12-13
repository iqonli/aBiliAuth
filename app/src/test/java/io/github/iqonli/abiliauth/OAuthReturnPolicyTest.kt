// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth
import io.github.iqonli.abiliauth.web.OAuthReturnPolicy
import org.junit.Assert.*
import org.junit.Test
class OAuthReturnPolicyTest {
    private val callback="https://passport.bilibili.com/pc/passport/snsLogin?csrf_state=local-state&sns_platform=qq&code=test-code"
    @Test fun acceptsMatchingState() {assertEquals(callback,OAuthReturnPolicy.validate(callback,"local-state"))}
    @Test fun rejectsUnrelatedState() {assertTrue(runCatching {OAuthReturnPolicy.validate(callback,"other")}.isFailure)}
    @Test fun requiresActiveLogin() {assertTrue(runCatching {OAuthReturnPolicy.validate(callback,null)}.isFailure)}
    @Test fun rejectsDifferentHostAndDuplicateState() {
        assertTrue(runCatching {OAuthReturnPolicy.validate(callback.replace("passport.bilibili.com","example.com"),"local-state")}.isFailure)
        assertTrue(runCatching {OAuthReturnPolicy.validate(callback+"&csrf_state=local-state","local-state")}.isFailure)
    }
    @Test fun extractsStateFromQqRedirect() {
        val u="https://graph.qq.com/oauth2.0/show?redirect_uri="+java.net.URLEncoder.encode(callback,"UTF-8")
        assertEquals("local-state",OAuthReturnPolicy.expectedState(u))
    }
}

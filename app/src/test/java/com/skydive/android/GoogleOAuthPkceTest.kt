package com.skydive.android

import com.skydive.android.auth.GoogleOAuthPkce
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleOAuthPkceTest {

    @Test
    fun generatesValidPkceVerifierAndChallenge() {
        val v = GoogleOAuthPkce.generateCodeVerifier(64)
        assertEquals(64, v.length)
        assertTrue(v.matches(Regex("^[A-Za-z0-9\\-._~]+$")))

        val challenge = GoogleOAuthPkce.computeCodeChallenge(v)
        assertTrue(challenge.isNotBlank())
        assertFalse(challenge.contains("="))
        assertFalse(challenge.contains("+"))
        assertFalse(challenge.contains("/"))

        // RFC 7636 Appendix B known vector
        val rfcVerifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expectedChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        assertEquals(expectedChallenge, GoogleOAuthPkce.computeCodeChallenge(rfcVerifier))
    }

    @Test
    fun buildsAuthorizationUrlWithPkceAndRedirectUri() {
        val url = GoogleOAuthPkce.buildAuthorizationUrl(
            clientId = "test-id.apps.googleusercontent.com",
            codeChallenge = "abc123",
            state = "xyz789"
        )
        assertTrue(url.startsWith(GoogleOAuthPkce.AUTH_ENDPOINT))
        assertTrue(url.contains("code_challenge=abc123"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("state=xyz789"))
        assertTrue(url.contains("client_id=test-id.apps.googleusercontent.com"))
    }

    @Test
    fun validatesCsrfStateStrictly() {
        assertTrue(GoogleOAuthPkce.validateRedirectState("abc", "abc"))
        assertFalse(GoogleOAuthPkce.validateRedirectState("abc", "def"))
        assertFalse(GoogleOAuthPkce.validateRedirectState("abc", null))
        assertFalse(GoogleOAuthPkce.validateRedirectState("", ""))
    }
}

package com.gazneftgroup.mail.data.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthResultTest {

    @Test
    fun `parses google payload`() {
        val payload = """{"tokens":{"access_token":"ya29.a","refresh_token":"1//r","expiry_date":1893456000000},"userInfo":{"email":"ada@gmail.com","name":"Ada"}}"""
        val result = OAuthResult.parse("google", payload)
        assertNotNull(result)
        assertEquals("google", result!!.provider)
        assertEquals("ada@gmail.com", result.email)
        assertEquals("Ada", result.displayName)
        assertEquals("ya29.a", result.accessToken)
        assertEquals("1//r", result.refreshToken)
        assertEquals(1893456000000L, result.expiryDate)
    }

    @Test
    fun `parses microsoft payload and normalises expires_in`() {
        val before = System.currentTimeMillis()
        val payload = """{"tokens":{"access_token":"EwA","refresh_token":"M.R3","expires_in":3600},"userInfo":{"email":"ada@outlook.com","name":"Ada L"}}"""
        val result = OAuthResult.parse("microsoft", payload)
        assertNotNull(result)
        assertEquals("microsoft", result!!.provider)
        assertEquals("ada@outlook.com", result.email)
        assertEquals("Ada L", result.displayName)
        assertEquals("EwA", result.accessToken)
        assertEquals("M.R3", result.refreshToken)
        assertTrue(result.expiryDate!! in before + 3_599_000..before + 3_601_000 + 5_000)
    }

    @Test
    fun `tolerates missing optional fields`() {
        val payload = """{"tokens":{"access_token":"x"},"userInfo":{"email":"a@b.c"}}"""
        val result = OAuthResult.parse("google", payload)
        assertNotNull(result)
        assertEquals("", result!!.displayName)
        assertEquals(null, result.refreshToken)
        assertEquals(null, result.expiryDate)
    }

    @Test
    fun `rejects unknown providers`() {
        val payload = """{"tokens":{"access_token":"x"},"userInfo":{"email":"a@b.c"}}"""
        assertNull(OAuthResult.parse("yahoo", payload))
        assertNull(OAuthResult.parse(null, payload))
        assertNull(OAuthResult.parse("", payload))
    }

    @Test
    fun `rejects payloads without email or token`() {
        assertNull(OAuthResult.parse("google", null))
        assertNull(OAuthResult.parse("google", ""))
        assertNull(OAuthResult.parse("google", "not json"))
        assertNull(OAuthResult.parse("google", """{"tokens":{"access_token":"x"},"userInfo":{}}"""))
        assertNull(OAuthResult.parse("google", """{"tokens":{},"userInfo":{"email":"a@b.c"}}"""))
    }
}

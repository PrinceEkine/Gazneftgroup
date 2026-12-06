package com.gazneftgroup.mail.data.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthResultTest {

    private companion object {
        const val CODE = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
    }

    @Test
    fun `ok status with a claim code and address is a linked result`() {
        assertEquals(
            OAuthResult.Linked(CODE, "ada@example.com"),
            OAuthResult.parse("ok", CODE, " ada@example.com ", null),
        )
    }

    @Test
    fun `ok status without a well-formed claim code is treated as failure`() {
        assertTrue(OAuthResult.parse("ok", null, "ada@example.com", null) is OAuthResult.Failed)
        assertTrue(OAuthResult.parse("ok", "short", "ada@example.com", null) is OAuthResult.Failed)
    }

    @Test
    fun `ok status without a usable address is treated as failure`() {
        assertTrue(OAuthResult.parse("ok", CODE, "", null) is OAuthResult.Failed)
        assertTrue(OAuthResult.parse("ok", CODE, "not-an-address", null) is OAuthResult.Failed)
    }

    @Test
    fun `error status carries the server message`() {
        assertEquals(
            OAuthResult.Failed("Sign-in was cancelled."),
            OAuthResult.parse("error", null, null, "Sign-in was cancelled."),
        )
    }

    @Test
    fun `missing or unknown status falls back to a generic error`() {
        assertTrue(OAuthResult.parse(null, null, null, null) is OAuthResult.Failed)
        assertTrue(OAuthResult.parse("token", CODE, "a@b.c", null) is OAuthResult.Failed)
    }

    @Test
    fun `long text from a forged link is truncated`() {
        val result = OAuthResult.parse("error", null, null, "x".repeat(5000)) as OAuthResult.Failed
        assertEquals(200, result.message.length)
    }
}

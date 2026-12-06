package com.gazneftgroup.backend

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import com.gazneftgroup.backend.mail.CredentialCipher
import com.gazneftgroup.backend.mail.StoredCredentials
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.spec.SecretKeySpec
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

class CredentialCipherTest {

    private val cipher = CredentialCipher(
        SecretKeySpec(ByteArray(32).also(SecureRandom()::nextBytes), "AES"),
        ObjectMapper().registerKotlinModule()
    )
    private val creds = StoredCredentials(password = "hunter2", refreshToken = "1//refresh", expiryDate = 42L)

    @Test
    fun `round trip`() {
        val blob = cipher.encrypt(creds, "uid-a", "acct-1")
        assertEquals(creds, cipher.decrypt(blob, "uid-a", "acct-1"))
    }

    @Test
    fun `ciphertext reveals nothing and never repeats`() {
        val a = cipher.encrypt(creds, "uid-a", "acct-1")
        val b = cipher.encrypt(creds, "uid-a", "acct-1")
        assertNotEquals(a, b)
        assertFalse(a.contains("hunter2"))
    }

    @Test
    fun `a blob copied to another account does not decrypt`() {
        val blob = cipher.encrypt(creds, "uid-a", "acct-1")
        assertThrows<AEADBadTagException> { cipher.decrypt(blob, "uid-b", "acct-1") }
        assertThrows<AEADBadTagException> { cipher.decrypt(blob, "uid-a", "acct-2") }
    }
}

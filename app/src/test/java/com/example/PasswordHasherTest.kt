package com.example

import com.example.util.PasswordHasher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordHasherTest {

    @Test
    fun hashAndVerifyPassword_validatesCorrectAndRejectsWrongPassword() {
        val hash1 = PasswordHasher.hashPassword("Rahasia123!")
        val hash2 = PasswordHasher.hashPassword("Rahasia123!")

        assertNotEquals(hash1, hash2)
        assertTrue(PasswordHasher.verifyPassword("Rahasia123!", hash1))
        assertTrue(PasswordHasher.verifyPassword("Rahasia123!", hash2))
        assertFalse(PasswordHasher.verifyPassword("SalahPassword", hash1))
        assertFalse(PasswordHasher.verifyPassword("Rahasia123!", "invalid_format"))
    }
}

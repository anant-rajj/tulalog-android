package com.hisaabkitaab.ledger.security

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passphrase-derived AES-256-GCM encryption for Hisaab Kitaab vault backups.
 *
 * Uses a user-controlled passphrase (PBKDF2WithHmacSHA256) instead of Android Keystore alone,
 * because Android wipes Keystore keys on app uninstall — which would make surviving vault backups
 * undecryptable after reinstall.
 *
 * Binary format:
 *   [1 byte version=1][16 byte salt][12 byte GCM IV][ciphertext + 16 byte auth tag]
 */
object VaultCrypto {
    private const val FORMAT_VERSION: Byte = 1
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 600_000
    private val rng = SecureRandom()

    fun encrypt(plaintext: ByteArray, passphrase: CharArray): ByteArray {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = deriveKey(passphrase, salt)

        val aad = ByteBuffer.allocate(1 + SALT_BYTES).put(FORMAT_VERSION).put(salt).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(plaintext)

        return ByteBuffer.allocate(1 + SALT_BYTES + IV_BYTES + ciphertext.size)
            .put(FORMAT_VERSION)
            .put(salt)
            .put(iv)
            .put(ciphertext)
            .array()
    }

    fun decrypt(payload: ByteArray, passphrase: CharArray): ByteArray {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        require(payload.size > 1 + SALT_BYTES + IV_BYTES + 16) { "Invalid backup payload" }

        val buf = ByteBuffer.wrap(payload)
        val version = buf.get()
        require(version == FORMAT_VERSION) { "Unsupported backup version: $version" }

        val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
        val iv = ByteArray(IV_BYTES).also { buf.get(it) }
        val ciphertext = ByteArray(buf.remaining()).also { buf.get(it) }

        val aad = ByteBuffer.allocate(1 + SALT_BYTES).put(version).put(salt).array()
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(ciphertext)
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
}

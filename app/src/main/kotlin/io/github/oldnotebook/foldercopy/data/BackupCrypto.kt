package io.github.oldnotebook.foldercopy.data

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Provides AES-256-GCM password-based encryption and decryption for exported settings,
 * profiles, and schedules backups. Transferred files remain unencrypted on the NAS.
 */
object BackupCrypto {
  private const val PBKDF2_ALGO = "PBKDF2WithHmacSHA256"
  private const val CIPHER_ALGO = "AES/GCM/NoPadding"
  private const val ITERATIONS = 65_536
  private const val KEY_LENGTH_BITS = 256
  private const val GCM_TAG_BITS = 128
  private const val SALT_BYTES = 16
  private const val IV_BYTES = 12

  /**
   * Encrypts a plaintext JSON backup string with [password] using AES-256-GCM.
   * If [password] is blank, returns the plaintext JSON directly.
   */
  fun encryptBackup(plainJson: String, password: String): String {
    if (password.isBlank()) return plainJson

    val random = SecureRandom()
    val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
    val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }

    val secretKey = deriveAesKey(password.toCharArray(), salt)
    val cipher = Cipher.getInstance(CIPHER_ALGO)
    cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
    val cipherBytes = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

    val encoder = Base64.getEncoder()
    val saltB64 = encoder.encodeToString(salt)
    val ivB64 = encoder.encodeToString(iv)
    val payloadB64 = encoder.encodeToString(cipherBytes)

    return """{
  "encrypted": true,
  "kdf": "$PBKDF2_ALGO",
  "cipher": "$CIPHER_ALGO",
  "iterations": $ITERATIONS,
  "salt": "$saltB64",
  "iv": "$ivB64",
  "payload": "$payloadB64"
}"""
  }

  /**
   * Decrypts a backup string created by [encryptBackup]. If the payload is unencrypted JSON,
   * returns it as-is. Throws an exception if the password is missing or invalid.
   */
  fun decryptBackup(rawBackup: String, password: String): String {
    val trimmed = rawBackup.trim()
    val isEncrypted = Regex(""""encrypted"\s*:\s*true""").containsMatchIn(trimmed)
    if (!isEncrypted) {
      return rawBackup
    }
    if (password.isBlank()) {
      throw IllegalArgumentException("This backup is encrypted. Please enter the backup password.")
    }

    val saltB64 = extractJsonStringField(trimmed, "salt")
      ?: throw IllegalArgumentException("Missing salt in encrypted backup.")
    val ivB64 = extractJsonStringField(trimmed, "iv")
      ?: throw IllegalArgumentException("Missing IV in encrypted backup.")
    val payloadB64 = extractJsonStringField(trimmed, "payload")
      ?: throw IllegalArgumentException("Missing payload in encrypted backup.")

    val decoder = Base64.getDecoder()
    val salt = decoder.decode(saltB64)
    val iv = decoder.decode(ivB64)
    val cipherBytes = decoder.decode(payloadB64)

    val secretKey = deriveAesKey(password.toCharArray(), salt)
    val cipher = Cipher.getInstance(CIPHER_ALGO)
    cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
    val decryptedBytes = runCatching {
      cipher.doFinal(cipherBytes)
    }.getOrElse {
      throw IllegalArgumentException("Incorrect backup password or corrupted backup payload.")
    }
    return String(decryptedBytes, Charsets.UTF_8)
  }

  private fun extractJsonStringField(json: String, field: String): String? {
    val regex = Regex(""""$field"\s*:\s*"([^"]+)"""")
    return regex.find(json)?.groupValues?.getOrNull(1)
  }

  /**
   * Derives a 256-bit AES key from a password and random salt using PBKDF2-HMAC-SHA256.
   */
  private fun deriveAesKey(password: CharArray, salt: ByteArray): SecretKeySpec {
    val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_LENGTH_BITS)
    val factory = SecretKeyFactory.getInstance(PBKDF2_ALGO)
    val keyBytes = factory.generateSecret(spec).encoded
    spec.clearPassword()
    return SecretKeySpec(keyBytes, "AES")
  }
}

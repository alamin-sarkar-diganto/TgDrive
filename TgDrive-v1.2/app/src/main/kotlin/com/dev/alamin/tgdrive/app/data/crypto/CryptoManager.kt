package com.dev.alamin.tgdrive.app.data.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Client-side encryption, done before any byte reaches Telegram.
 *
 * How it works:
 * - One AES-256 master key lives in the Android Keystore (alias
 *   "tgdrive_master") and never leaves it. Files are encrypted with
 *   AES/GCM/NoPadding; the 12-byte IV is prepended to the encrypted file.
 * - When encryption is switched on, the user sets a passphrase. Only its
 *   PBKDF2-HmacSHA256 hash (120,000 iterations) and a random salt are stored.
 *   The passphrase itself is never stored. The key is usable only after the
 *   passphrase is entered once per app session (unlock); the unlock flag is
 *   in-memory only and is lost when the app process dies.
 * - If the passphrase is forgotten, encrypted files cannot be opened again.
 *   That is stated on the Settings screen and in the README.
 */
class CryptoManager {

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "tgdrive_master"
        private const val PBKDF2_ITERATIONS = 120_000
    }

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    private fun masterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    /** Encrypt [input] into [output]. Output = 12-byte IV + ciphertext. */
    fun encryptFile(input: File, output: File) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val iv = cipher.iv
        FileOutputStream(output).use { fileOut ->
            fileOut.write(iv)
            CipherOutputStream(fileOut, cipher).use { cipherOut ->
                FileInputStream(input).use { inputStream ->
                    inputStream.copyTo(cipherOut)
                }
            }
        }
    }

    /** Decrypt a file produced by [encryptFile] into [output]. */
    fun decryptFile(input: File, output: File) {
        FileInputStream(input).use { fileIn ->
            val iv = ByteArray(12)
            val read = fileIn.read(iv)
            require(read == 12) { "Not an encrypted TGDrive file" }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                masterKey(),
                GCMParameterSpec(128, iv)
            )
            CipherInputStream(fileIn, cipher).use { cipherIn ->
                FileOutputStream(output).use { fileOut ->
                    cipherIn.copyTo(fileOut)
                }
            }
        }
    }

    fun newSalt(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }

    fun hashPassphrase(passphrase: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
    }

    fun encodeBase64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun decodeBase64(value: String): ByteArray =
        Base64.decode(value, Base64.NO_WRAP)

    /** Verify the passphrase against the stored hash/salt. Sets the session unlock. */
    fun verifyPassphrase(
        passphrase: String,
        storedHashBase64: String,
        storedSaltBase64: String
    ): Boolean {
        if (storedHashBase64.isEmpty() || storedSaltBase64.isEmpty()) return false
        val salt = decodeBase64(storedSaltBase64)
        val hash = hashPassphrase(passphrase, salt)
        val ok = hash.contentEquals(decodeBase64(storedHashBase64))
        _unlocked.value = ok
        return ok
    }

    /** True when encryption is on but no passphrase has been set yet. */
    fun needsPassphrase(storedHashBase64: String): Boolean = storedHashBase64.isEmpty()

    fun lock() {
        _unlocked.value = false
    }
}

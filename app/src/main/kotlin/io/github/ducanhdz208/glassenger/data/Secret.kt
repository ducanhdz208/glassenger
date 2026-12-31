package io.github.ducanhdz208.glassenger.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The login, locked with a key that never leaves the phone's secure hardware. */
class Secret(context: Context, name: String) {

    private val file = AtomicFile(File(context.noBackupFilesDir, "$name.bin"))

    fun exists(): Boolean = file.baseFile.exists()

    @Synchronized
    fun read(): String? = try {
        val bytes = file.readFully()
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, lock(), GCMParameterSpec(128, bytes, 0, NONCE))
        cipher.doFinal(bytes, NONCE, bytes.size - NONCE).decodeToString()
    } catch (_: IOException) {
        null
    } catch (e: IllegalArgumentException) { // too short to be one
        Log.w("Glassenger", "The saved login is damaged", e)
        null
    } catch (e: GeneralSecurityException) {
        Log.w("Glassenger", "The saved login can no longer be read", e)
        null
    }

    /** Either the whole new one is there afterwards or still the old one. */
    @Synchronized
    fun write(value: String) {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, lock())
        val bytes = cipher.iv + cipher.doFinal(value.encodeToByteArray())
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    @Synchronized
    fun forget() {
        file.delete()
    }

    private fun lock(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val purpose = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, purpose)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val ALIAS = "login"
        const val CIPHER = "AES/GCM/NoPadding"
        const val NONCE = 12
    }
}

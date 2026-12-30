package com.shahsara.segaclub

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keep the key non-exportable and bind each ciphertext to its preference name. */
internal object SessionStorage {
    private const val alias = "shahsara.session.v1"
    private const val prefix = "protected.v1."

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    @Synchronized fun read(prefs: SharedPreferences, name: String): String {
        val encoded = prefs.getString(prefix + name, null)
        if (encoded == null) {
            val legacy = prefs.getString(name, null) ?: return ""
            write(prefs, name, legacy)
            return legacy
        }
        return runCatching {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            require(bytes.size >= 28)
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
                updateAAD(name.toByteArray())
                doFinal(bytes, 12, bytes.size - 12).decodeToString()
            }
        }.getOrDefault("")
    }

    @Synchronized fun write(prefs: SharedPreferences, name: String, value: String) {
        val editor = prefs.edit().remove(name).remove(prefix + name)
        if (value.isNotEmpty()) {
            val encoded = runCatching {
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.ENCRYPT_MODE, key())
                    require(iv.size == 12)
                    updateAAD(name.toByteArray())
                    Base64.encodeToString(iv + doFinal(value.toByteArray()), Base64.NO_WRAP)
                }
            }.getOrNull()
            if (encoded != null) editor.putString(prefix + name, encoded)
        }
        editor.apply()
    }
}

/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.nas

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Saved NAS profiles, in app-private preferences (the app is excluded from backups). Passwords are
 * encrypted with an AES key that stays inside the Android Keystore.
 */
class NasStore(context: Context) {
    private val prefs = context.getSharedPreferences("nas", Context.MODE_PRIVATE)
    private var entries = NasCodec.decode(prefs.getString(KEY, null).orEmpty())
    private val state = MutableStateFlow(entries.map { it.profile })
    val profiles: StateFlow<List<NasProfile>> = state.asStateFlow()

    fun profile(id: String): NasProfile? = state.value.firstOrNull { it.id == id }

    /** Empty if none was saved, or if the key was lost and it must be typed again. */
    fun password(id: String): String {
        val secret = entries.firstOrNull { it.profile.id == id }?.secret.orEmpty()
        if (secret.isEmpty()) return ""
        return runCatching {
            val bytes = Base64.decode(secret, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_LENGTH))
            String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH), Charsets.UTF_8)
        }.getOrDefault("")
    }

    /** Throws if the password cannot be encrypted; it is never stored in the clear. */
    fun save(profile: NasProfile, password: String) {
        val secret = if (password.isEmpty()) "" else encrypt(password)
        val entry = StoredNas(profile, secret)
        val index = entries.indexOfFirst { it.profile.id == profile.id }
        write(if (index < 0) entries + entry else entries.toMutableList().also { it[index] = entry })
    }

    fun remove(id: String) = write(entries.filter { it.profile.id != id })

    private fun write(next: List<StoredNas>) {
        prefs.edit().putString(KEY, NasCodec.encode(next)).apply()
        entries = next
        state.value = next.map { it.profile }
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY = "profiles"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "shopdeck.nas"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}

// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Repositório criptografado das contas de nuvem conectadas usando chave AES-256-GCM
 * armazenada no Android Keystore. Nunca grava tokens/chaves em texto claro.
 */
object CloudAccountStore {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "liquidfiles_cloud_aes_v1"
    private const val PREFS_NAME = "liquidfiles_cloud_secure"
    private const val KEY_ENCRYPTED_PAYLOAD = "accounts_enc_v1"
    private const val KEY_ENCRYPTED_CLIENT_IDS = "oauth_client_ids_enc_v1"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var prefs: SharedPreferences? = null
    private val _accounts = MutableStateFlow<List<CloudAccount>>(emptyList())
    val accounts: StateFlow<List<CloudAccount>> = _accounts.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        val encrypted = p.getString(KEY_ENCRYPTED_PAYLOAD, null)
        _accounts.value = if (encrypted.isNullOrBlank()) {
            emptyList()
        } else {
            val rawJson = runCatching { decrypt(encrypted) }.getOrNull()
            decode(rawJson)
        }
    }

    fun find(context: Context, id: String?): CloudAccount? {
        if (id.isNullOrBlank()) return null
        init(context)
        return _accounts.value.firstOrNull { it.id == id }
    }

    @Synchronized
    fun save(context: Context, account: CloudAccount) {
        init(context)
        val current = _accounts.value.toMutableList()
        val idx = current.indexOfFirst { it.id == account.id }
        if (idx >= 0) current[idx] = account else current += account
        persist(current)
    }

    @Synchronized
    fun updateTokens(
        context: Context,
        id: String,
        accessToken: String,
        refreshToken: String? = null,
        expiresAt: Long = 0L,
    ): CloudAccount? {
        init(context)
        val current = _accounts.value.toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val updated = current[idx].copy(
            accessToken = accessToken,
            refreshToken = refreshToken?.takeIf { it.isNotBlank() } ?: current[idx].refreshToken,
            tokenExpiresAt = expiresAt,
        )
        current[idx] = updated
        persist(current)
        return updated
    }

    @Synchronized
    fun updateQuota(context: Context, id: String, quota: CloudQuota) {
        init(context)
        val current = _accounts.value.toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return
        current[idx] = current[idx].copy(
            usedBytes = quota.usedBytes,
            totalBytes = quota.totalBytes,
        )
        persist(current)
    }

    @Synchronized
    fun delete(context: Context, id: String) {
        init(context)
        persist(_accounts.value.filterNot { it.id == id })
    }

    private fun persist(list: List<CloudAccount>) {
        _accounts.value = list
        val plain = encode(list)
        val cipherB64 = encrypt(plain)
        prefs?.edit()?.putString(KEY_ENCRYPTED_PAYLOAD, cipherB64)?.apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val packed = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, packed, 0, iv.size)
        System.arraycopy(cipherBytes, 0, packed, iv.size, cipherBytes.size)
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        if (packed.size <= GCM_IV_BYTES) return "[]"
        val iv = packed.copyOfRange(0, GCM_IV_BYTES)
        val cipherBytes = packed.copyOfRange(GCM_IV_BYTES, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = cipher.doFinal(cipherBytes)
        return String(plain, StandardCharsets.UTF_8)
    }

    private fun decode(raw: String?): List<CloudAccount> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<CloudAccount>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun encode(list: List<CloudAccount>): String =
        runCatching { json.encodeToString(list) }.getOrDefault("[]")

    @Synchronized
    fun getCustomClientId(context: Context, provider: CloudProvider): String =
        getCustomOAuthMapValue(context, provider.name)

    @Synchronized
    fun saveCustomClientId(context: Context, provider: CloudProvider, clientId: String) {
        saveCustomOAuthMapValue(context, provider.name, clientId)
    }

    @Synchronized
    fun getCustomClientSecret(context: Context, provider: CloudProvider): String =
        getCustomOAuthMapValue(context, "${provider.name}__SECRET")

    @Synchronized
    fun saveCustomClientSecret(context: Context, provider: CloudProvider, clientSecret: String) {
        saveCustomOAuthMapValue(context, "${provider.name}__SECRET", clientSecret)
    }

    private fun getCustomOAuthMapValue(context: Context, key: String): String {
        init(context)
        val encrypted = prefs?.getString(KEY_ENCRYPTED_CLIENT_IDS, null) ?: return ""
        val raw = runCatching { decrypt(encrypted) }.getOrNull() ?: return ""
        val map = runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
        return map[key]?.trim().orEmpty()
    }

    private fun saveCustomOAuthMapValue(context: Context, key: String, value: String) {
        init(context)
        val encrypted = prefs?.getString(KEY_ENCRYPTED_CLIENT_IDS, null)
        val current = if (encrypted.isNullOrBlank()) {
            emptyMap()
        } else {
            val raw = runCatching { decrypt(encrypted) }.getOrNull()
            runCatching { json.decodeFromString<Map<String, String>>(raw.orEmpty()) }.getOrDefault(emptyMap())
        }.toMutableMap()
        val trimmed = value.trim()
        if (trimmed.isBlank()) current.remove(key) else current[key] = trimmed
        val encoded = runCatching { json.encodeToString(current) }.getOrDefault("{}")
        prefs?.edit()?.putString(KEY_ENCRYPTED_CLIENT_IDS, encrypt(encoded))?.apply()
    }
}

package com.example.feature.wififreedom

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

private val Context.wifiFreedomVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "wifi_freedom_vault"
)

data class DecryptedRouterCredential(
    val gatewayHost: String,
    val username: String,
    val password: String
)

/**
 * Isolated AES-256-GCM Android Keystore vault for router credentials and
 * user-approved local self-signed router certificate SHA-256 fingerprints.
 *
 * - Session-Only credentials live purely in process memory and are never written to disk.
 * - Save Securely credentials are encrypted with an AndroidKeyStore AES-256-GCM key
 *   (random 12-byte IV per write) inside DataStore.
 * - Never logs usernames, passwords, or decrypted payloads.
 */
@Singleton
class SecureCredentialManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val keystoreAlias = "a2z_wifi_freedom_router_vault_v1"
    private val keyGatewayHost = stringPreferencesKey("vault_gateway_host")
    private val keyEncUsername = stringPreferencesKey("vault_enc_username")
    private val keyEncPassword = stringPreferencesKey("vault_enc_password")
    private val keyTrustedCertFingerprints = stringSetPreferencesKey("vault_trusted_cert_sha256")

    private val _sessionOnlyCredential = MutableStateFlow<DecryptedRouterCredential?>(null)
    val sessionOnlyCredential: StateFlow<DecryptedRouterCredential?> = _sessionOnlyCredential.asStateFlow()

    val vaultMetaFlow: Flow<SavedVaultMeta> = context.wifiFreedomVaultDataStore.data.map { prefs ->
        val host = prefs[keyGatewayHost].orEmpty()
        val hasUser = !prefs[keyEncUsername].isNullOrBlank()
        val hasPass = !prefs[keyEncPassword].isNullOrBlank()
        val trusted = prefs[keyTrustedCertFingerprints].orEmpty()
        SavedVaultMeta(
            hasSavedCredentials = host.isNotBlank() && hasUser && hasPass,
            gatewayHost = host,
            savedUsernamePreview = if (hasUser) "Saved (encrypted)" else "",
            trustedCertCount = trusted.size
        )
    }

    suspend fun saveCredentials(
        gatewayHost: String,
        username: String,
        password: String,
        mode: CredentialSaveMode
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanHost = gatewayHost.trim()
        if (cleanHost.isBlank() || username.isBlank()) return@withContext false

        if (mode == CredentialSaveMode.SESSION_ONLY) {
            _sessionOnlyCredential.value = DecryptedRouterCredential(cleanHost, username, password)
            return@withContext true
        }

        val encUser = encryptString(username) ?: return@withContext false
        val encPass = encryptString(password) ?: return@withContext false
        context.wifiFreedomVaultDataStore.edit { prefs ->
            prefs[keyGatewayHost] = cleanHost
            prefs[keyEncUsername] = encUser
            prefs[keyEncPassword] = encPass
        }
        _sessionOnlyCredential.value = DecryptedRouterCredential(cleanHost, username, password)
        true
    }

    suspend fun loadSavedCredentialsFor(gatewayHost: String): DecryptedRouterCredential? =
        withContext(Dispatchers.IO) {
            val cleanHost = gatewayHost.trim()
            val mem = _sessionOnlyCredential.value
            if (mem != null && mem.gatewayHost.equals(cleanHost, ignoreCase = true)) {
                return@withContext mem
            }
            val prefs = runCatching { context.wifiFreedomVaultDataStore.data.first() }.getOrNull()
                ?: return@withContext null
            val storedHost = prefs[keyGatewayHost].orEmpty()
            if (!storedHost.equals(cleanHost, ignoreCase = true)) return@withContext null
            val encUser = prefs[keyEncUsername] ?: return@withContext null
            val encPass = prefs[keyEncPassword] ?: return@withContext null
            val user = decryptString(encUser) ?: return@withContext null
            val pass = decryptString(encPass) ?: return@withContext null
            DecryptedRouterCredential(storedHost, user, pass)
        }

    suspend fun saveTrustedCertificateFingerprint(host: String, sha256: String) {
        val cleanHost = host.trim().lowercase()
        val cleanFp = normalizeFingerprint(sha256)
        if (cleanHost.isBlank() || cleanFp.isBlank()) return
        withContext(Dispatchers.IO) {
            context.wifiFreedomVaultDataStore.edit { prefs ->
                val cur = prefs[keyTrustedCertFingerprints].orEmpty()
                prefs[keyTrustedCertFingerprints] = cur + "$cleanHost|$cleanFp"
            }
        }
    }

    suspend fun isCertificateFingerprintTrusted(host: String, sha256: String): Boolean {
        val cleanHost = host.trim().lowercase()
        val cleanFp = normalizeFingerprint(sha256)
        if (cleanHost.isBlank() || cleanFp.isBlank()) return false
        return withContext(Dispatchers.IO) {
            val prefs = runCatching { context.wifiFreedomVaultDataStore.data.first() }.getOrNull()
                ?: return@withContext false
            val entry = "$cleanHost|$cleanFp"
            entry in prefs[keyTrustedCertFingerprints].orEmpty()
        }
    }

    suspend fun logoutAndWipe(wipeTrustedCerts: Boolean = false) {
        _sessionOnlyCredential.value = null
        withContext(Dispatchers.IO) {
            context.wifiFreedomVaultDataStore.edit { prefs ->
                prefs.remove(keyGatewayHost)
                prefs.remove(keyEncUsername)
                prefs.remove(keyEncPassword)
                if (wipeTrustedCerts) {
                    prefs.remove(keyTrustedCertFingerprints)
                }
            }
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(keystoreAlias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keystoreAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptString(plain: String): String? = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val payload = ByteArray(iv.size + cipherText.size)
        System.arraycopy(iv, 0, payload, 0, iv.size)
        System.arraycopy(cipherText, 0, payload, iv.size, cipherText.size)
        Base64.encodeToString(payload, Base64.NO_WRAP)
    }.getOrNull()

    private fun decryptString(encoded: String): String? = runCatching {
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        if (payload.size <= 12) return@runCatching null
        val iv = payload.copyOfRange(0, 12)
        val cipherBytes = payload.copyOfRange(12, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }.getOrNull()

    companion object {
        fun normalizeFingerprint(raw: String): String =
            raw.uppercase().replace(":", "").replace(" ", "").trim()
    }
}

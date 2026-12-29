package com.example.feature.tvremote

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

private val Context.tvRemoteVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "tv_remote_vault"
)

/**
 * Isolated AES-256-GCM Android Keystore vault for saved TV profiles and pairing tokens
 * (Samsung Tizen tokens, LG webOS client-keys, Sony PSK keys).
 * Never logs raw tokens or credentials.
 */
@Singleton
class TvRemoteVault @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val keystoreAlias = "a2z_tv_remote_vault_v1"
    private val keyProfilesJson = stringPreferencesKey("saved_tv_profiles_v1")
    private val keyTokensMapEnc = stringPreferencesKey("enc_pairing_tokens_v1")
    private val keyActiveProfileId = stringPreferencesKey("active_tv_profile_id_v1")

    val profilesFlow: Flow<List<SavedTvProfile>> = context.tvRemoteVaultDataStore.data.map { prefs ->
        decodeProfiles(prefs[keyProfilesJson].orEmpty())
    }

    suspend fun loadActiveProfileId(): String? = withContext(Dispatchers.IO) {
        runCatching { context.tvRemoteVaultDataStore.data.first()[keyActiveProfileId] }.getOrNull()
    }

    suspend fun saveActiveProfileId(profileId: String?) = withContext(Dispatchers.IO) {
        context.tvRemoteVaultDataStore.edit { prefs ->
            if (profileId.isNullOrBlank()) {
                prefs.remove(keyActiveProfileId)
            } else {
                prefs[keyActiveProfileId] = profileId
            }
        }
    }

    suspend fun upsertProfile(profile: SavedTvProfile) = withContext(Dispatchers.IO) {
        context.tvRemoteVaultDataStore.edit { prefs ->
            val current = decodeProfiles(prefs[keyProfilesJson].orEmpty()).toMutableList()
            val idx = current.indexOfFirst { it.id == profile.id }
            if (idx >= 0) {
                current[idx] = profile
            } else {
                current.add(0, profile)
            }
            prefs[keyProfilesJson] = encodeProfiles(current.take(24))
            prefs[keyActiveProfileId] = profile.id
        }
    }

    suspend fun deleteProfile(profileId: String) = withContext(Dispatchers.IO) {
        context.tvRemoteVaultDataStore.edit { prefs ->
            val updated = decodeProfiles(prefs[keyProfilesJson].orEmpty()).filterNot { it.id == profileId }
            prefs[keyProfilesJson] = encodeProfiles(updated)
            if (prefs[keyActiveProfileId] == profileId) {
                val next = updated.firstOrNull()?.id
                if (next != null) prefs[keyActiveProfileId] = next else prefs.remove(keyActiveProfileId)
            }
        }
        savePairingToken(profileId, null)
    }

    suspend fun savePairingToken(profileId: String, token: String?) = withContext(Dispatchers.IO) {
        val currentMap = loadAllTokensInternal().toMutableMap()
        if (token.isNullOrBlank()) {
            currentMap.remove(profileId)
        } else {
            currentMap[profileId] = token
        }
        val json = JSONObject().apply {
            currentMap.forEach { (k, v) -> put(k, v) }
        }.toString()
        val encrypted = encryptString(json) ?: return@withContext
        context.tvRemoteVaultDataStore.edit { prefs ->
            prefs[keyTokensMapEnc] = encrypted
        }
    }

    suspend fun getPairingToken(profileId: String): String? = withContext(Dispatchers.IO) {
        loadAllTokensInternal()[profileId]?.takeIf { it.isNotBlank() }
    }

    private suspend fun loadAllTokensInternal(): Map<String, String> {
        val prefs = runCatching { context.tvRemoteVaultDataStore.data.first() }.getOrNull() ?: return emptyMap()
        val enc = prefs[keyTokensMapEnc] ?: return emptyMap()
        val raw = decryptString(enc) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k, obj.optString(k))
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodeProfiles(profiles: List<SavedTvProfile>): String {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("brand", p.brand.name)
                    put("transport", p.transport.name)
                    put("protocol", p.protocol.name)
                    put("hostIp", p.hostIp)
                    put("port", p.port)
                    put("btAddress", p.btAddress)
                    put("codeSetIndex", p.codeSetIndex)
                    put("lastConnectedMs", p.lastConnectedMs)
                    put("hasPairingToken", p.hasPairingToken)
                    put("supportsText", p.supportsText)
                    put("supportsTouchpad", p.supportsTouchpad)
                    put("modelHint", p.modelHint)
                    put("adbPort", p.adbPort)
                    put("adbTlsPort", p.adbTlsPort)
                    put("adbPairingPort", p.adbPairingPort)
                    put("useAdbTls", p.useAdbTls)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeProfiles(raw: String): List<SavedTvProfile> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val brand = runCatching { TvBrand.valueOf(o.optString("brand")) }.getOrDefault(TvBrand.SAMSUNG)
                    val transport = runCatching { TvTransport.valueOf(o.optString("transport")) }.getOrDefault(TvTransport.IR)
                    val protocol = runCatching { TvProtocol.valueOf(o.optString("protocol")) }.getOrDefault(brand.irProtocol)
                    add(
                        SavedTvProfile(
                            id = o.optString("id"),
                            name = o.optString("name", brand.displayName),
                            brand = brand,
                            transport = transport,
                            protocol = protocol,
                            hostIp = o.optString("hostIp"),
                            port = o.optInt("port", 0),
                            btAddress = o.optString("btAddress"),
                            codeSetIndex = o.optInt("codeSetIndex", 0),
                            lastConnectedMs = o.optLong("lastConnectedMs", 0L),
                            hasPairingToken = o.optBoolean("hasPairingToken", false),
                            supportsText = o.optBoolean("supportsText", protocol.supportsText),
                            supportsTouchpad = o.optBoolean("supportsTouchpad", protocol.supportsTouchpad),
                            modelHint = o.optString("modelHint"),
                            adbPort = o.optInt("adbPort", 5555),
                            adbTlsPort = o.optInt("adbTlsPort", 0),
                            adbPairingPort = o.optInt("adbPairingPort", 0),
                            useAdbTls = o.optBoolean("useAdbTls", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(keystoreAlias, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                keystoreAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encryptString(plain: String): String? = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(1 + iv.size + ct.size)
        packed[0] = iv.size.toByte()
        System.arraycopy(iv, 0, packed, 1, iv.size)
        System.arraycopy(ct, 0, packed, 1 + iv.size, ct.size)
        Base64.encodeToString(packed, Base64.NO_WRAP)
    }.getOrNull()

    private fun decryptString(encoded: String): String? = runCatching {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = packed[0].toInt() and 0xFF
        val iv = packed.copyOfRange(1, 1 + ivLen)
        val ct = packed.copyOfRange(1 + ivLen, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()
}

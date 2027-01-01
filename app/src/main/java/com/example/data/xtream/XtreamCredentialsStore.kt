package com.example.data.xtream

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.xtreamSecretsStore by preferencesDataStore(name = "nextgen_xtream_vault")

data class XtreamVaultState(
    val profiles: List<XtreamProfile> = emptyList(),
    val activeProfileId: String? = null
) {
    val activeProfile: XtreamProfile?
        get() = profiles.firstOrNull { it.id == activeProfileId }
}

/**
 * Hardware-backed Android Keystore AES/GCM encrypted credential vault stored in Jetpack DataStore.
 * Keeps Xtream Codes server URL, username, and password encrypted at rest with zero deprecated
 * alpha dependencies and full multi-profile switching/logout support.
 */
class XtreamCredentialsStore(private val context: Context) {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val listType = Types.newParameterizedType(List::class.java, XtreamProfile::class.java)
    private val listAdapter = moshi.adapter<List<XtreamProfile>>(listType)

    val vaultState: Flow<XtreamVaultState> = context.xtreamSecretsStore.data.map { prefs ->
        val encrypted = prefs[KEY_PROFILES_ENC].orEmpty()
        val activeId = prefs[KEY_ACTIVE_PROFILE_ID]
        val decoded = if (encrypted.isNotBlank()) decryptJson(encrypted) else emptyList()
        XtreamVaultState(
            profiles = decoded,
            activeProfileId = activeId?.takeIf { id -> decoded.any { it.id == id } }
        )
    }

    suspend fun upsertAndActivate(profile: XtreamProfile) = withContext(Dispatchers.IO) {
        context.xtreamSecretsStore.edit { prefs ->
            val current = prefs[KEY_PROFILES_ENC]
                ?.takeIf { it.isNotBlank() }
                ?.let { decryptJson(it) }
                ?.toMutableList()
                ?: mutableListOf()

            val existingIdx = current.indexOfFirst { it.id == profile.id }
            if (existingIdx >= 0) {
                current[existingIdx] = profile
            } else {
                current.add(0, profile)
            }
            prefs[KEY_PROFILES_ENC] = encryptJson(current)
            prefs[KEY_ACTIVE_PROFILE_ID] = profile.id
        }
    }

    suspend fun selectActiveProfile(profileId: String) = withContext(Dispatchers.IO) {
        context.xtreamSecretsStore.edit { prefs ->
            prefs[KEY_ACTIVE_PROFILE_ID] = profileId
        }
    }

    suspend fun removeProfile(profileId: String) = withContext(Dispatchers.IO) {
        context.xtreamSecretsStore.edit { prefs ->
            val current = prefs[KEY_PROFILES_ENC]
                ?.takeIf { it.isNotBlank() }
                ?.let { decryptJson(it) }
                ?.filterNot { it.id == profileId }
                ?: emptyList()
            prefs[KEY_PROFILES_ENC] = if (current.isEmpty()) "" else encryptJson(current)
            if (prefs[KEY_ACTIVE_PROFILE_ID] == profileId) {
                val nextId = current.firstOrNull()?.id
                if (nextId != null) {
                    prefs[KEY_ACTIVE_PROFILE_ID] = nextId
                } else {
                    prefs.remove(KEY_ACTIVE_PROFILE_ID)
                }
            }
        }
    }

    suspend fun logoutActive() = withContext(Dispatchers.IO) {
        context.xtreamSecretsStore.edit { prefs ->
            prefs.remove(KEY_ACTIVE_PROFILE_ID)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptJson(profiles: List<XtreamProfile>): String {
        val plainBytes = listAdapter.toJson(profiles).toByteArray(StandardCharsets.UTF_8)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainBytes)
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptJson(encoded: String): List<XtreamProfile> {
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_LENGTH) return emptyList()
            val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
            val cipherText = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val json = String(cipher.doFinal(cipherText), StandardCharsets.UTF_8)
            listAdapter.fromJson(json).orEmpty()
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "nextgen_xtream_aes_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LENGTH = 12
        val KEY_PROFILES_ENC = stringPreferencesKey("xtream_profiles_gcm")
        val KEY_ACTIVE_PROFILE_ID = stringPreferencesKey("xtream_active_profile_id")
    }
}

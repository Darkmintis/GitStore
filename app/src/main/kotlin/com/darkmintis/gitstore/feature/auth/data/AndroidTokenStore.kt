package com.darkmintis.gitstore.feature.auth.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import co.touchlab.kermit.Logger
import com.darkmintis.gitstore.core.domain.model.DeviceTokenSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

class AndroidTokenStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: TokenCipher,
) : TokenStore {
    
    private companion object {
        val ACCESS_TOKEN_KEY = stringPreferencesKey("access_token")
        val TOKEN_TYPE_KEY = stringPreferencesKey("token_type")
        val EXPIRES_IN_KEY = stringPreferencesKey("expires_in")
        val REFRESH_TOKEN_KEY = stringPreferencesKey("refresh_token")
        val REFRESH_EXPIRES_IN_KEY = stringPreferencesKey("refresh_token_expires_in")
        val SCOPE_KEY = stringPreferencesKey("scope")
    }
    
    override suspend fun save(token: DeviceTokenSuccess) {
        // Encrypt before editing so a Keystore failure leaves the stored values untouched.
        val accessToken = cipher.encrypt(token.accessToken)
        val refreshToken = token.refreshToken?.let(cipher::encrypt).orEmpty()
        dataStore.edit { preferences ->
            preferences[ACCESS_TOKEN_KEY] = accessToken
            preferences[TOKEN_TYPE_KEY] = token.tokenType
            preferences[EXPIRES_IN_KEY] = token.expiresIn.toString()
            preferences[REFRESH_TOKEN_KEY] = refreshToken
            preferences[REFRESH_EXPIRES_IN_KEY] = token.refreshTokenExpiresIn?.toString() ?: ""
            preferences[SCOPE_KEY] = token.scope ?: "repo,user"
        }
    }
    
    override suspend fun load(): DeviceTokenSuccess? {
        val preferences = dataStore.data.first()
        val storedAccess = preferences[ACCESS_TOKEN_KEY]
        val tokenType = preferences[TOKEN_TYPE_KEY]
        if (storedAccess.isNullOrEmpty() || tokenType.isNullOrEmpty()) return null

        // An unreadable token reads as signed out. It is kept, in case the failure is temporary.
        val accessToken = reveal(storedAccess) ?: return null
        val storedRefresh = preferences[REFRESH_TOKEN_KEY]?.takeIf { it.isNotEmpty() }

        val token = DeviceTokenSuccess(
            accessToken = accessToken,
            tokenType = tokenType,
            expiresIn = preferences[EXPIRES_IN_KEY]?.toLongOrNull() ?: 28800L,
            refreshToken = storedRefresh?.let(::reveal),
            refreshTokenExpiresIn = preferences[REFRESH_EXPIRES_IN_KEY]?.toLongOrNull(),
            scope = preferences[SCOPE_KEY] ?: "repo,user"
        )
        if (!cipher.isEncrypted(storedAccess)) encryptPlainTextToken(token)
        return token
    }

    private fun reveal(stored: String): String? =
        if (cipher.isEncrypted(stored)) cipher.decrypt(stored) else stored

    /** Upgrades a token saved by 1.4.x or earlier. Failing must not sign the user out. */
    private suspend fun encryptPlainTextToken(token: DeviceTokenSuccess) {
        try {
            save(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w { "Could not encrypt the stored token: ${e::class.simpleName}" }
        }
    }
    
    override suspend fun clear() {
        dataStore.edit { preferences ->
            preferences.remove(ACCESS_TOKEN_KEY)
            preferences.remove(TOKEN_TYPE_KEY)
            preferences.remove(EXPIRES_IN_KEY)
            preferences.remove(REFRESH_TOKEN_KEY)
            preferences.remove(REFRESH_EXPIRES_IN_KEY)
            preferences.remove(SCOPE_KEY)
        }
    }
}

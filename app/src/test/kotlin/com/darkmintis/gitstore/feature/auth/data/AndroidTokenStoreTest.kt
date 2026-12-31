package com.darkmintis.gitstore.feature.auth.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.darkmintis.gitstore.core.domain.model.DeviceTokenSuccess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AndroidTokenStoreTest {
    private val accessKey = stringPreferencesKey("access_token")
    private val refreshKey = stringPreferencesKey("refresh_token")
    private val typeKey = stringPreferencesKey("token_type")

    private class MemoryDataStore(initial: Preferences) : DataStore<Preferences> {
        override val data = MutableStateFlow(initial)
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    /** Reversible stand-in: the real Keystore only exists on a device. */
    private class FakeCipher(var broken: Boolean = false) : TokenCipher {
        override fun encrypt(plainText: String): String {
            check(!broken) { "no keystore" }
            return "enc1:" + plainText.reversed()
        }

        override fun isEncrypted(stored: String) = stored.startsWith("enc1:")

        override fun decrypt(stored: String): String? =
            if (broken) null else stored.removePrefix("enc1:").reversed()
    }

    private val token = DeviceTokenSuccess(
        accessToken = "access-123",
        tokenType = "bearer",
        refreshToken = "refresh-456",
    )

    private fun plainTextStore() = MemoryDataStore(
        mutablePreferencesOf(accessKey to "access-123", typeKey to "bearer", refreshKey to "refresh-456"),
    )

    @Test
    fun `tokens are not written as plain text`() = runTest {
        val data = MemoryDataStore(emptyPreferences())
        val store = AndroidTokenStore(data, FakeCipher())

        store.save(token)

        assertEquals("enc1:321-ssecca", data.data.value[accessKey])
        assertEquals("enc1:654-hserfer", data.data.value[refreshKey])
        assertEquals("access-123", store.load()?.accessToken)
        assertEquals("refresh-456", store.load()?.refreshToken)
    }

    @Test
    fun `a plain text token from an older version stays signed in and gets encrypted`() = runTest {
        val data = plainTextStore()

        val loaded = AndroidTokenStore(data, FakeCipher()).load()

        assertEquals("access-123", loaded?.accessToken)
        assertEquals("refresh-456", loaded?.refreshToken)
        assertEquals("enc1:321-ssecca", data.data.value[accessKey])
    }

    @Test
    fun `failing to encrypt an old token keeps the user signed in`() = runTest {
        val data = plainTextStore()

        val loaded = AndroidTokenStore(data, FakeCipher(broken = true)).load()

        assertEquals("access-123", loaded?.accessToken)
        assertEquals("access-123", data.data.value[accessKey])
    }

    @Test
    fun `a token that cannot be decrypted reads as signed out and is kept`() = runTest {
        val data = MemoryDataStore(emptyPreferences())
        val cipher = FakeCipher()
        AndroidTokenStore(data, cipher).save(token)

        cipher.broken = true

        assertNull(AndroidTokenStore(data, cipher).load())
        assertEquals("enc1:321-ssecca", data.data.value[accessKey])
    }

    @Test
    fun `clear removes the token`() = runTest {
        val data = MemoryDataStore(emptyPreferences())
        val store = AndroidTokenStore(data, FakeCipher())
        store.save(token)

        store.clear()

        assertNull(store.load())
        assertNull(data.data.value[accessKey])
    }
}

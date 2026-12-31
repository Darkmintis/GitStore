package com.darkmintis.gitstore.feature.auth.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.darkmintis.gitstore.core.data.local.data_store.createDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore

/** Runs against the real Android Keystore, with its own key so the app's key is left alone. */
@RunWith(AndroidJUnit4::class)
class KeystoreTokenCipherTest {
    private val alias = "gitstore_token_test"
    private val cipher = KeystoreTokenCipher(alias)

    @Test
    fun roundTripsWithoutLeavingPlainText() {
        val stored = cipher.encrypt("gho_example")

        assertTrue(cipher.isEncrypted(stored))
        assertFalse(stored.contains("gho_example"))
        assertEquals("gho_example", cipher.decrypt(stored))
        assertEquals("gho_example", KeystoreTokenCipher(alias).decrypt(stored))
        assertNotEquals(stored, cipher.encrypt("gho_example"))
    }

    @Test
    fun upgradesAPlainTextTokenInARealDataStore() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "token_test_${System.nanoTime()}.preferences_pb")
        val dataStore = createDataStore { file.absolutePath }
        val accessKey = stringPreferencesKey("access_token")
        dataStore.edit {
            it[accessKey] = "gho_old_plain"
            it[stringPreferencesKey("token_type")] = "bearer"
        }

        assertEquals("gho_old_plain", AndroidTokenStore(dataStore, cipher).load()?.accessToken)

        val stored = dataStore.data.first()[accessKey].orEmpty()
        assertTrue(cipher.isEncrypted(stored))
        assertFalse(file.readText().contains("gho_old_plain"))
        assertEquals("gho_old_plain", AndroidTokenStore(dataStore, cipher).load()?.accessToken)
        file.delete()
        Unit
    }

    @Test
    fun unreadableValuesReturnNull() {
        val stored = cipher.encrypt("gho_example")
        assertNull(cipher.decrypt("enc1:not-base64!"))
        assertNull(cipher.decrypt("enc1:"))

        // What a restore onto another device looks like: same data, different key.
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
        assertNull(cipher.decrypt(stored))
    }
}

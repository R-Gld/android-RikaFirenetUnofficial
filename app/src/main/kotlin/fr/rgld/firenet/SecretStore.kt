package fr.rgld.firenet

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import fr.rgld.firenet.core.api.CookieStorage
import fr.rgld.firenet.core.repository.Credentials
import fr.rgld.firenet.core.repository.CredentialsProvider
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Credentials and session cookies, encrypted with a key held by the Android Keystore. */
class SecretStore(context: Context) : CookieStorage, CredentialsProvider {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    val hasCredentials: Boolean get() = prefs.contains(EMAIL) && prefs.contains(PASSWORD)

    override suspend fun credentials(): Credentials? = withContext(Dispatchers.IO) {
        val email = read(EMAIL)
        val password = read(PASSWORD)
        if (email == null || password == null) null else Credentials(email, password)
    }

    suspend fun saveCredentials(credentials: Credentials) = withContext(Dispatchers.IO) {
        write(EMAIL, credentials.email)
        write(PASSWORD, credentials.password)
    }

    suspend fun clear() = withContext(Dispatchers.IO) { prefs.edit(commit = true) { clear() } }

    override fun load(): List<String> = read(COOKIES)?.lines()?.filter { it.isNotEmpty() }.orEmpty()

    override fun save(setCookieHeaders: List<String>) = write(COOKIES, setCookieHeaders.joinToString("\n"))

    private fun write(name: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.iv + cipher.doFinal(value.toByteArray())
        prefs.edit { putString(name, Base64.encodeToString(encrypted, Base64.NO_WRAP)) }
    }

    /** Null when absent, or when the key was lost: the user then simply logs in again. */
    private fun read(name: String): String? {
        val encrypted = Base64.decode(prefs.getString(name, null) ?: return null, Base64.NO_WRAP)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, encrypted, 0, IV_SIZE))
            String(cipher.doFinal(encrypted, IV_SIZE, encrypted.size - IV_SIZE))
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    @Synchronized
    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "firenet_secrets"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val EMAIL = "email"
        const val PASSWORD = "password"
        const val COOKIES = "cookies"
    }
}

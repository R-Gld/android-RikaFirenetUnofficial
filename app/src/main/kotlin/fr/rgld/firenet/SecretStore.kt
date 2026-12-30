package fr.rgld.firenet

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import fr.rgld.firenet.core.EventLog
import fr.rgld.firenet.core.api.CookieStorage
import fr.rgld.firenet.core.api.FirenetException
import fr.rgld.firenet.core.repository.Credentials
import fr.rgld.firenet.core.repository.CredentialsProvider
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Credentials and session cookies, encrypted with a key held by the Android Keystore. */
class SecretStore(context: Context, private val journal: EventLog) : CookieStorage, CredentialsProvider {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    val hasCredentials: Boolean get() = prefs.contains(EMAIL) && prefs.contains(PASSWORD)

    /** Null when the user has to log in again; throws when the phone cannot read them for now. */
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

    // Cookies can always be replaced by logging in again: losing them must never stop a request.
    private var savedCookies: List<String>? = null

    override fun load(): List<String> = try {
        read(COOKIES)?.lines()?.filter { it.isNotEmpty() }.orEmpty()
    } catch (_: FirenetException.Storage) {
        emptyList()
    }

    override fun save(setCookieHeaders: List<String>) {
        if (setCookieHeaders == savedCookies) return
        try {
            write(COOKIES, setCookieHeaders.joinToString("\n"))
            savedCookies = setCookieHeaders
        } catch (_: FirenetException.Storage) {
        }
    }

    private fun write(name: String, value: String) = keystore("write $name") {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.iv + cipher.doFinal(value.toByteArray())
        prefs.edit { putString(name, Base64.encodeToString(encrypted, Base64.NO_WRAP)) }
    }

    /** Null when absent, or when the key was lost: the user then simply logs in again. */
    private fun read(name: String): String? {
        val stored = prefs.getString(name, null) ?: return null
        return keystore("read $name") {
            try {
                val encrypted = Base64.decode(stored, Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, encrypted, 0, IV_SIZE))
                String(cipher.doFinal(encrypted, IV_SIZE, encrypted.size - IV_SIZE))
            } catch (e: Exception) {
                // Encrypted with another key, or damaged: trying again would not help.
                if (e !is AEADBadTagException && e !is IllegalArgumentException && e !is IndexOutOfBoundsException) throw e
                journal.log("Secure storage: $name is lost, $e")
                null
            }
        }
    }

    /** The Android Keystore sometimes fails for a moment, with all kinds of exceptions. */
    private fun <T> keystore(action: String, block: () -> T): T {
        var failure: Exception? = null
        repeat(3) { attempt ->
            if (attempt > 0) Thread.sleep(150L * attempt)
            try {
                return block()
            } catch (e: KeyPermanentlyInvalidatedException) {
                journal.log("Secure storage: key invalidated, starting over")
                KeyStore.getInstance(PROVIDER).apply { load(null) }.deleteEntry(KEY_ALIAS)
                failure = e
            } catch (e: Exception) {
                failure = e
            }
        }
        journal.log("Secure storage: $action failed, $failure")
        throw FirenetException.Storage(failure!!)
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

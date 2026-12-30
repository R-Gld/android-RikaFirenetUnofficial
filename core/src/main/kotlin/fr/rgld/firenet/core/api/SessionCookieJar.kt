package fr.rgld.firenet.core.api

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/** Where cookies survive a restart. The app must provide an encrypted implementation. */
interface CookieStorage {
    fun load(): List<String>
    fun save(setCookieHeaders: List<String>)
}

class InMemoryCookieStorage : CookieStorage {
    private var saved = emptyList<String>()
    override fun load() = saved
    override fun save(setCookieHeaders: List<String>) { saved = setCookieHeaders }
}

/** Keeps the cookies of the single Firenet host. */
internal class SessionCookieJar(private val baseUrl: HttpUrl, private val storage: CookieStorage) : CookieJar {
    private val cookies: MutableList<Cookie> by lazy {
        storage.load().mapNotNull { Cookie.parse(baseUrl, it) }.toMutableList()
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { new ->
            this.cookies.removeAll { it.name == new.name && it.domain == new.domain && it.path == new.path }
            this.cookies += new
        }
        persist()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        if (cookies.removeAll { it.expiresAt <= now }) persist()
        return cookies.filter { it.matches(url) }
    }

    @Synchronized
    fun clear() {
        cookies.clear()
        persist()
    }

    private fun persist() = storage.save(cookies.map { it.toString() })
}

package com.nova.player

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Account(
    val id: String,
    val name: String,
    val type: String, // "xtream" or "m3u"
    val url: String,  // server address or playlist link
    val username: String,
    val password: String,
)

/**
 * Multiple accounts: save, edit, delete.
 * Link and password are encrypted (AES-GCM) with a key held in the Android Keystore.
 */
class AccountManager(context: Context) {

    private val prefs = context.getSharedPreferences("nova_accounts", Context.MODE_PRIVATE)

    @Synchronized
    fun list(): List<Account> {
        val all = read()
        return (0 until all.length()).map { decode(all.getJSONObject(it)) }
    }

    fun get(id: String): Account? = list().firstOrNull { it.id == id }

    /** Blank id adds a new account. A blank password while editing keeps the saved one. */
    @Synchronized
    fun save(id: String, name: String, type: String, url: String, username: String, password: String) {
        val all = read()
        val index = (0 until all.length()).firstOrNull { all.getJSONObject(it).getString("id") == id }
        val old = index?.let { decode(all.getJSONObject(it)) }
        val isXtream = type == "xtream"

        require(name.isNotBlank()) { "Enter an account name" }
        var link = url.trim()
        require(link.isNotEmpty()) { "Enter the server address or playlist link" }
        if (!link.contains("://")) link = "http://$link"
        require(link.startsWith("http://") || link.startsWith("https://")) { "Link must start with http or https" }
        if (isXtream) {
            link = link.replace(Regex("/(player_api|get)\\.php.*$"), "").trimEnd('/')
        }

        val user = if (isXtream) username.trim() else ""
        val pass = when {
            !isXtream -> ""
            password.isNotEmpty() -> password
            else -> old?.password.orEmpty()
        }
        if (isXtream) require(user.isNotEmpty() && pass.isNotEmpty()) { "Enter username and password" }

        val item = JSONObject()
            .put("id", old?.id ?: UUID.randomUUID().toString())
            .put("name", name.trim())
            .put("type", if (isXtream) "xtream" else "m3u")
            .put("url", encrypt(link))
            .put("username", user)
            .put("password", encrypt(pass))
        if (index != null) all.put(index, item) else all.put(item)
        write(all)
    }

    @Synchronized
    fun delete(id: String) {
        val all = read()
        val kept = JSONArray()
        for (i in 0 until all.length()) {
            if (all.getJSONObject(i).getString("id") != id) kept.put(all.getJSONObject(i))
        }
        write(kept)
    }

    private fun read() = JSONArray(prefs.getString("list", "[]"))

    private fun write(all: JSONArray) {
        prefs.edit().putString("list", all.toString()).apply()
    }

    private fun decode(o: JSONObject) = Account(
        id = o.getString("id"),
        name = o.getString("name"),
        type = o.getString("type"),
        url = runCatching { decrypt(o.getString("url")) }.getOrDefault(""),
        username = o.optString("username"),
        password = runCatching { decrypt(o.getString("password")) }.getOrDefault(""),
    )

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(MODE)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.iv + cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(data, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val data = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(MODE)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        return String(cipher.doFinal(data, 12, data.size - 12), Charsets.UTF_8)
    }

    private companion object {
        const val ALIAS = "nova_account_key"
        const val MODE = "AES/GCM/NoPadding"
    }
}

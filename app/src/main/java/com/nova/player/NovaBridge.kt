package com.nova.player

import android.content.Intent
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.Executors

/** Connects index.html to Android. Saved passwords and stream links are never sent to the page. */
class NovaBridge(private val activity: MainActivity, private val web: WebView) {

    private val accounts = AccountManager(activity.applicationContext)
    private val io = Executors.newCachedThreadPool()

    @Volatile private var all: List<Channel> = emptyList()
    @Volatile private var visible: List<Channel> = emptyList()
    @Volatile private var live = true
    @Volatile private var latestRequest = 0
    @Volatile private var closed = false

    @JavascriptInterface
    fun getAccounts(): String = JSONArray(
        accounts.list().map {
            JSONObject()
                .put("id", it.id)
                .put("name", it.name)
                .put("type", it.type)
                .put("url", it.url)
                .put("username", it.username)
        }
    ).toString()

    /** Returns "" on success, otherwise the message to show. */
    @JavascriptInterface
    fun saveAccount(json: String): String = try {
        val o = JSONObject(json)
        accounts.save(
            o.optString("id"), o.optString("name"), o.optString("type"),
            o.optString("url"), o.optString("username"), o.optString("password"),
        )
        ""
    } catch (e: IllegalArgumentException) {
        e.message ?: "Check the details"
    } catch (e: Exception) {
        "Could not save the account"
    }

    @JavascriptInterface
    fun deleteAccount(id: String) = accounts.delete(id)

    @JavascriptInterface
    fun load(requestId: Int, accountId: String, section: String) {
        latestRequest = requestId
        all = emptyList()
        visible = emptyList()
        io.execute {
            var error = ""
            try {
                val account = accounts.get(accountId) ?: throw LoadError("Account not found")
                val result = PlaylistRepository.load(account, section)
                if (requestId != latestRequest) return@execute
                live = section != "movie"
                all = result
                visible = result
            } catch (e: LoadError) {
                error = e.message ?: "Could not load"
            } catch (e: UnknownHostException) {
                error = "Server not found. Check the address and your internet."
            } catch (e: SocketTimeoutException) {
                error = "The server did not answer in time"
            } catch (e: OutOfMemoryError) {
                error = "This playlist is too large for this device"
            } catch (e: Exception) {
                error = "Could not load (${e.javaClass.simpleName})"
            }
            run("window.onLoaded($requestId, ${JSONObject.quote(error)})")
        }
    }

    @JavascriptInterface
    fun getCategories(): String = JSONArray(all.map { it.group }.distinct()).toString()

    /** One page of channels for the chosen category and search text. */
    @JavascriptInterface
    fun getItems(category: String, search: String, offset: Int, limit: Int): String {
        val filtered = all.filter {
            (category.isEmpty() || it.group == category) && it.name.contains(search, ignoreCase = true)
        }
        visible = filtered
        val page = JSONArray()
        for (i in offset until minOf(offset + limit, filtered.size)) {
            page.put(JSONObject().put("i", i).put("name", filtered[i].name).put("logo", filtered[i].logo))
        }
        return JSONObject().put("total", filtered.size).put("items", page).toString()
    }

    @JavascriptInterface
    fun play(index: Int) {
        val list = visible
        if (index !in list.indices) return
        PlaybackQueue.items = list
        PlaybackQueue.index = index
        PlaybackQueue.live = live
        web.post { activity.startActivity(Intent(activity, PlayerActivity::class.java)) }
    }

    @JavascriptInterface
    fun showKeyboard() {
        web.post {
            activity.getSystemService(InputMethodManager::class.java)
                .showSoftInput(web, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun run(script: String) {
        web.post { if (!closed) web.evaluateJavascript(script, null) }
    }

    fun close() {
        closed = true
        io.shutdownNow()
    }
}

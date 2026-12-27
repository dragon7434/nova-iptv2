package com.nova.player

import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Channel(
    val name: String,
    val group: String,
    val logo: String,
    val url: String,
    val fallbackUrl: String = "",
)

/** An error whose message is safe to show on screen (never contains a password). */
class LoadError(message: String) : IOException(message)

/** Reads channels from an Xtream Codes server or an M3U playlist. */
object PlaylistRepository {

    const val USER_AGENT = "NOVAPlayer/1.0"

    fun load(account: Account, section: String): List<Channel> =
        if (account.type == "xtream") loadXtream(account, section) else loadM3u(account.url)

    private fun loadXtream(a: Account, section: String): List<Channel> {
        val base = a.url.trimEnd('/')
        val api = "$base/player_api.php?username=${query(a.username)}&password=${query(a.password)}"
        checkLogin(api)

        val movie = section == "movie"
        val categories = HashMap<String, String>()
        readObjects("$api&action=${if (movie) "get_vod_categories" else "get_live_categories"}") { o ->
            categories[o["category_id"].orEmpty()] = o["category_name"] ?: "Other"
        }

        val result = ArrayList<Channel>()
        readObjects("$api&action=${if (movie) "get_vod_streams" else "get_live_streams"}") { o ->
            val id = o["stream_id"]
            if (id != null) {
                val kind = if (movie) "movie" else "live"
                val path = "$base/$kind/${Uri.encode(a.username)}/${Uri.encode(a.password)}/$id"
                val ext = o["container_extension"] ?: "mp4"
                result.add(
                    Channel(
                        name = o["name"] ?: "Channel $id",
                        group = categories[o["category_id"].orEmpty()] ?: "Other",
                        logo = o["stream_icon"].orEmpty(),
                        url = if (movie) "$path.$ext" else "$path.ts",
                        fallbackUrl = if (movie) "" else "$path.m3u8",
                    )
                )
            }
        }
        return result
    }

    private fun checkLogin(api: String) {
        val body = open(api).bufferedReader().use { it.readText() }
        val user = runCatching { JSONObject(body).getJSONObject("user_info") }.getOrNull()
            ?: throw LoadError("This server did not give an Xtream reply. Check the address.")
        if (user.optInt("auth") != 1) throw LoadError("Wrong username or password")
        val status = user.optString("status")
        if (status.isNotEmpty() && !status.equals("Active", true)) throw LoadError("Account status: $status")
    }

    private fun readObjects(url: String, onObject: (Map<String, String>) -> Unit) {
        JsonReader(InputStreamReader(open(url), Charsets.UTF_8)).use { reader ->
            reader.setLenient(true)
            if (reader.peek() != JsonToken.BEGIN_ARRAY) throw LoadError("Unexpected reply from the server")
            reader.beginArray()
            while (reader.hasNext()) onObject(readFlat(reader))
            reader.endArray()
        }
    }

    private fun readFlat(reader: JsonReader): Map<String, String> {
        val map = HashMap<String, String>()
        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName()
            when (reader.peek()) {
                JsonToken.STRING, JsonToken.NUMBER -> map[key] = reader.nextString()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return map
    }

    private fun loadM3u(url: String): List<Channel> {
        val result = ArrayList<Channel>()
        var name = ""
        var group = "Other"
        var logo = ""
        var isSingleStream = false

        open(url).bufferedReader().use { reader ->
            reader.forEachLine { raw ->
                val line = raw.trim().removePrefix("\uFEFF")
                when {
                    line.startsWith("#EXT-X-") -> isSingleStream = true
                    line.startsWith("#EXTINF") -> {
                        logo = attribute(line, "tvg-logo")
                        group = attribute(line, "group-title").ifBlank { "Other" }
                        name = title(line)
                    }
                    line.startsWith("#EXTGRP:") -> group = line.substringAfter(':').trim()
                    line.isEmpty() || line.startsWith("#") -> Unit
                    else -> {
                        if (line.contains("://")) {
                            result.add(Channel(name.ifBlank { "Channel ${result.size + 1}" }, group, logo, line))
                        }
                        name = ""
                        group = "Other"
                        logo = ""
                    }
                }
            }
        }
        // A link to one HLS stream rather than a channel list.
        if (isSingleStream) return listOf(Channel("Stream", "Other", "", url))
        if (result.isEmpty()) throw LoadError("No channels found in this playlist")
        return result
    }

    private fun attribute(line: String, key: String): String =
        Regex("$key=\"([^\"]*)\"").find(line)?.groupValues?.get(1).orEmpty()

    /** Text after the first comma that is not inside quotes. */
    private fun title(line: String): String {
        var quoted = false
        for (i in line.indices) {
            if (line[i] == '"') quoted = !quoted
            if (line[i] == ',' && !quoted) return line.substring(i + 1).trim()
        }
        return ""
    }

    private fun query(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun open(address: String): InputStream {
        var target = URL(address)
        repeat(6) {
            val connection = target.openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 45_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val code = connection.responseCode
            if (code == 200) return connection.inputStream
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            if (code !in 300..399 || location == null) throw LoadError("Server error $code")
            target = URL(target, location)
        }
        throw LoadError("Too many redirects")
    }
}

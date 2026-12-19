package ua.svitlo.mobile

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal val addressRegions = setOf("kyiv", "kyiv-region")
internal data class AddressItem(val id: String, val label: String)

internal class AddressClient private constructor(
    private val base: URI,
    private val load: (URI) -> String
) {
    companion object {
        fun configured(value: String, load: (URI) -> String = ::readAddressResponse): AddressClient? {
            val base = runCatching { URI(value.trim().trimEnd('/') + "/") }.getOrNull() ?: return null
            if (base.scheme != "https" || base.host.isNullOrBlank() || base.userInfo != null ||
                base.rawQuery != null || base.rawFragment != null) return null
            return AddressClient(base, load)
        }
    }

    private suspend fun get(route: String, region: String, vararg extra: Pair<String, String>): JSONObject {
        require(region in addressRegions && extra.all { it.second.trim().length in 1..120 })
        val query = (listOf("region" to region) + extra).joinToString("&") { (key, value) ->
            key + "=" + URLEncoder.encode(value.trim(), "UTF-8")
        }
        val uri = base.resolve("v1/" + route + "?" + query)
        return withContext(Dispatchers.IO) { JSONObject(load(uri)) }
    }

    private fun items(json: JSONObject): List<AddressItem> {
        val values = json.getJSONArray("items")
        require(values.length() <= 50)
        return (0 until values.length()).map { index ->
            val item = values.getJSONObject(index)
            val id = item.get("id") as String
            val label = item.get("label") as String
            require(id.length in 1..120 && label.isNotBlank() && label.length <= 200)
            AddressItem(id, label)
        }.distinctBy { it.id }
    }

    suspend fun places(region: String, query: String) = items(get("places", region, "q" to query))
    suspend fun streets(region: String, placeId: String, query: String) =
        items(get("streets", region, "placeId" to placeId, "q" to query))
    suspend fun houses(region: String, streetId: String, query: String) =
        items(get("houses", region, "streetId" to streetId, "q" to query))

    suspend fun groups(region: String, streetId: String, houseId: String): List<String> {
        val values = get("assignments", region, "streetId" to streetId, "houseId" to houseId).getJSONArray("groups")
        require(values.length() <= 30)
        val groupFormat = Regex("[1-9][0-9]{0,2}\\.[1-9][0-9]?")
        return (0 until values.length()).map { values.get(it) as String }
            .onEach { require(groupFormat.matches(it)) }.distinct()
    }
}

private fun readAddressResponse(uri: URI): String {
    val connection = uri.toURL().openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 6000
        connection.readTimeout = 8000
        connection.setRequestProperty("Accept", "application/json")
        if (connection.responseCode != 200) throw IOException("Address lookup unavailable")
        return connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val result = StringBuilder()
            val chunk = CharArray(4096)
            while (true) {
                val n = reader.read(chunk)
                if (n < 0) break
                if (result.length + n > 131072) throw IOException("Address response too large")
                result.append(chunk, 0, n)
            }
            result.toString()
        }
    } finally {
        connection.disconnect()
    }
}

package dev.kdmn.mpvdroid

import android.content.Context
import dev.kdmn.mpvdroid.core.Favorite
import org.json.JSONArray
import org.json.JSONObject

/** One favourites list shared by every source, in the order they were added. */
class FavoritesStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("mpv_droid_favorites", Context.MODE_PRIVATE)

    fun load(): List<Favorite> = runCatching {
        val array = JSONArray(preferences.getString(KEY, "[]"))
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            Favorite(item.getString("url"), item.getString("name"), item.getInt("source"))
        }
    }.getOrDefault(emptyList())

    fun save(favorites: List<Favorite>): Boolean {
        val array = JSONArray()
        favorites.forEach {
            array.put(JSONObject().put("url", it.url).put("name", it.name).put("source", it.source))
        }
        return preferences.edit().putString(KEY, array.toString()).commit()
    }

    private companion object {
        const val KEY = "channels"
    }
}

package com.rcj811.ktv

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** 待唱、最愛、唱過、每首歌的調整，全部只存在這台平板。 */
@Singleton
class KtvStore @Inject constructor(@ApplicationContext context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("ktv", Context.MODE_PRIVATE)

    fun loadSongs(name: String): List<Song> = readArray(name) { Song.from(it) }

    fun saveSongs(name: String, songs: List<Song>) {
        val array = JSONArray()
        songs.forEach { array.put(it.toJson()) }
        prefs.edit().putString(name, array.toString()).apply()
    }

    fun loadHistory(): List<SungRecord> = readArray("history") {
        SungRecord(Song.from(it.getJSONObject("song")), it.optInt("times", 1), it.optLong("at"))
    }

    fun saveHistory(records: List<SungRecord>) {
        val array = JSONArray()
        records.forEach {
            array.put(
                JSONObject().put("song", it.song.toJson()).put("times", it.times).put("at", it.lastAt)
            )
        }
        prefs.edit().putString("history", array.toString()).apply()
    }

    fun loadSetting(songId: String): SongSetting {
        val text = prefs.getString("song_$songId", null) ?: return SongSetting()
        return runCatching { SongSetting.from(JSONObject(text)) }.getOrDefault(SongSetting())
    }

    fun saveSetting(songId: String, setting: SongSetting) {
        prefs.edit().putString("song_$songId", setting.toJson().toString()).apply()
    }

    var autoNext: Boolean
        get() = prefs.getBoolean("auto_next", true)
        set(value) = prefs.edit().putBoolean("auto_next", value).apply()

    private fun <T> readArray(name: String, parse: (JSONObject) -> T): List<T> {
        val text = prefs.getString(name, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { index ->
                runCatching { parse(array.getJSONObject(index)) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }
}

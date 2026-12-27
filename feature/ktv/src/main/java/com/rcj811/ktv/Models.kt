package com.rcj811.ktv

import com.example.domain.model.youtube.video.Video
import com.example.media.audio.ChannelMode
import org.json.JSONObject

data class Song(
    val id: String,
    val title: String,
    val singer: String,
    val thumb: String?,
    val seconds: Long,
    /** 從手機點歌時，點的人的名字。 */
    val by: String = ""
) {
    fun toVideo() = Video(
        id = id,
        title = title,
        thumbnailUrl = thumb,
        description = "",
        publishTimestamp = null,
        infoType = null,
        uploaderName = singer,
        uploaderUrl = null,
        uploaderAvatarUrl = null,
        uploaderVerified = false,
        duration = seconds,
        viewCount = 0,
        textualUploadDate = null,
        streamType = null,
        shortFormContent = false
    )

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("singer", singer)
        .put("thumb", thumb ?: "")
        .put("seconds", seconds)
        .put("by", by)

    companion object {
        fun from(video: Video) = Song(
            id = video.id,
            title = video.title,
            singer = video.uploaderName.orEmpty(),
            thumb = video.thumbnailUrl,
            seconds = video.duration
        )

        fun from(json: JSONObject) = Song(
            id = json.getString("id"),
            title = json.optString("title"),
            singer = json.optString("singer"),
            thumb = json.optString("thumb").ifBlank { null },
            seconds = json.optLong("seconds"),
            by = json.optString("by")
        )
    }
}

/** 同一首歌可以點兩次，所以待唱清單每一筆有自己的編號。 */
data class QueueEntry(val uid: Long, val song: Song)

data class SungRecord(val song: Song, val times: Int, val lastAt: Long)

enum class VocalMode(val label: String) {
    ORIGINAL("原聲"),
    GUIDE("帶唱"),
    BACKING("純伴奏")
}

data class SongSetting(
    val key: Int = 0,
    val tempo: Int = 100,
    val vocal: VocalMode = VocalMode.ORIGINAL,
    val guide: Int = 30,
    val channel: ChannelMode = ChannelMode.STEREO
) {
    fun toJson(): JSONObject = JSONObject()
        .put("key", key)
        .put("tempo", tempo)
        .put("vocal", vocal.name)
        .put("guide", guide)
        .put("channel", channel.name)

    companion object {
        fun from(json: JSONObject) = SongSetting(
            key = json.optInt("key", 0),
            tempo = json.optInt("tempo", 100),
            vocal = VocalMode.entries.find { it.name == json.optString("vocal") } ?: VocalMode.ORIGINAL,
            guide = json.optInt("guide", 30),
            channel = ChannelMode.entries.find { it.name == json.optString("channel") } ?: ChannelMode.STEREO
        )
    }
}

enum class SearchKind(val label: String, private val suffix: String) {
    KTV("KTV 伴奏", " KTV 伴奏"),
    ORIGINAL("原唱 MV", " 官方 MV"),
    ALL("全部", "");

    fun query(text: String) = text.trim() + suffix
}

data class Loop(val startMs: Long, val endMs: Long?)

fun formatSeconds(total: Long): String {
    val s = total.coerceAtLeast(0)
    return if (s >= 3600) {
        "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60)
    } else {
        "%d:%02d".format(s / 60, s % 60)
    }
}

fun formatKey(key: Int): String = when {
    key > 0 -> "+$key"
    key < 0 -> "−${-key}"
    else -> "0"
}

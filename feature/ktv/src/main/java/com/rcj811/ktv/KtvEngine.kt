package com.rcj811.ktv

import android.os.SystemClock
import androidx.media3.session.MediaController
import com.example.domain.model.preferences.RepeatMode
import com.example.domain.model.youtube.video_detail.VideoDetail
import com.example.domain.repository.PlaybackPreferencesRepository
import com.example.domain.repository.VideoRepository
import com.example.domain.usecase.SelectStreamUseCase
import com.example.media.audio.ChannelMode
import com.example.media.manager.AudioEffectsManager
import com.example.media.manager.MediaPlaybackManager
import com.example.media.state_holder.NowPlayingStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** 點歌台的大腦：待唱清單、自動接歌、每首歌的 Key 和帶唱設定。全部在主執行緒上操作。 */
@Singleton
class KtvEngine @Inject constructor(
    private val store: KtvStore,
    private val playback: MediaPlaybackManager,
    private val effects: AudioEffectsManager,
    private val nowPlaying: NowPlayingStateHolder,
    private val videoRepository: VideoRepository,
    private val preferences: PlaybackPreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val selectStreams = SelectStreamUseCase()

    val controller: StateFlow<MediaController?> = playback.mediaControllerFlow
    val isPlaying: StateFlow<Boolean> = nowPlaying.isPlaying
    val vocalSupported: StateFlow<Boolean> = effects.isVocalRemovalSupported

    private var nextUid = 1L
    private val _queue = MutableStateFlow(store.loadSongs("queue").map { QueueEntry(nextUid++, it) })
    val queue: StateFlow<List<QueueEntry>> = _queue.asStateFlow()

    private val _favorites = MutableStateFlow(store.loadSongs("favorites"))
    val favorites: StateFlow<List<Song>> = _favorites.asStateFlow()

    private val _history = MutableStateFlow(store.loadHistory())
    val history: StateFlow<List<SungRecord>> = _history.asStateFlow()

    private val _current = MutableStateFlow<Song?>(null)
    val current: StateFlow<Song?> = _current.asStateFlow()

    private val _setting = MutableStateFlow(SongSetting())
    val setting: StateFlow<SongSetting> = _setting.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _autoNext = MutableStateFlow(store.autoNext)
    val autoNext: StateFlow<Boolean> = _autoNext.asStateFlow()

    private val _loop = MutableStateFlow<Loop?>(null)
    val loop: StateFlow<Loop?> = _loop.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private class CachedDetail(val detail: VideoDetail, val at: Long)

    private val details = HashMap<String, CachedDetail>()
    private var loadJob: Job? = null
    private var skipJob: Job? = null
    private var messageJob: Job? = null
    private var retried = false
    private var foreground = false

    /** 開著原本的音樂模式時，點歌台先不插手。 */
    private var suspended = false

    init {
        playback.onTrackEndedOverride = { if (suspended) false else { onEnded(); true } }
        playback.onPlayerErrorOverride = { id ->
            if (suspended) {
                false
            } else {
                if (id == _current.value?.id) onError()
                true
            }
        }
        scope.launch {
            effects.isVocalRemovalEnabled.collect { enabled ->
                if (!enabled && foreground && !suspended && separationWanted()) {
                    // 平板過熱時底層會自動停用人聲分離。
                    _setting.value = _setting.value.copy(vocal = VocalMode.ORIGINAL)
                    say("平板太熱，先暫停帶唱，等降溫後再打開")
                }
            }
        }
        scope.launch {
            while (true) {
                delay(150)
                val area = _loop.value ?: continue
                val end = area.endMs ?: continue
                val ctrl = controller.value ?: continue
                if (!suspended && ctrl.currentPosition >= end) ctrl.seekTo(area.startMs)
            }
        }
    }

    private fun separationWanted(): Boolean =
        vocalSupported.value && _setting.value.vocal != VocalMode.ORIGINAL

    // ---------- 待唱清單 ----------

    fun add(song: Song) {
        if (_current.value == null && _queue.value.isEmpty()) {
            play(song)
            return
        }
        updateQueue(_queue.value + QueueEntry(nextUid++, song))
        say("已點「${song.title}」，前面還有 ${_queue.value.size - 1} 首")
    }

    fun addNext(song: Song) {
        if (_current.value == null) {
            play(song)
            return
        }
        updateQueue(listOf(QueueEntry(nextUid++, song)) + _queue.value)
        say("已插播「${song.title}」，下一首就唱")
    }

    fun remove(uid: Long) = updateQueue(_queue.value.filterNot { it.uid == uid })

    fun move(uid: Long, step: Int) {
        val list = _queue.value.toMutableList()
        val from = list.indexOfFirst { it.uid == uid }
        val to = from + step
        if (from < 0 || to !in list.indices) return
        list.add(to, list.removeAt(from))
        updateQueue(list)
    }

    fun moveToTop(uid: Long) {
        val entry = _queue.value.find { it.uid == uid } ?: return
        updateQueue(listOf(entry) + _queue.value.filterNot { it.uid == uid })
    }

    fun shuffleQueue() = updateQueue(_queue.value.shuffled())

    fun clearQueue() = updateQueue(emptyList())

    fun playFromQueue(uid: Long) {
        val entry = _queue.value.find { it.uid == uid } ?: return
        updateQueue(_queue.value.filterNot { it.uid == uid })
        play(entry.song)
    }

    private fun updateQueue(list: List<QueueEntry>) {
        _queue.value = list
        store.saveSongs("queue", list.map { it.song })
        prefetchNext()
    }

    fun setAutoNext(on: Boolean) {
        _autoNext.value = on
        store.autoNext = on
    }

    // ---------- 最愛、唱過 ----------

    fun toggleFavorite(song: Song) {
        val list = _favorites.value
        _favorites.value = if (list.any { it.id == song.id }) {
            list.filterNot { it.id == song.id }
        } else {
            listOf(song.copy(by = "")) + list
        }
        store.saveSongs("favorites", _favorites.value)
    }

    fun clearHistory() {
        _history.value = emptyList()
        store.saveHistory(emptyList())
    }

    private fun remember(song: Song) {
        val old = _history.value.find { it.song.id == song.id }
        val record = SungRecord(song.copy(by = ""), (old?.times ?: 0) + 1, System.currentTimeMillis())
        _history.value = (listOf(record) + _history.value.filterNot { it.song.id == song.id }).take(300)
        store.saveHistory(_history.value)
    }

    // ---------- 播放 ----------

    fun play(song: Song) {
        val ctrl = controller.value
        if (ctrl == null) {
            say("播放器還在準備，請再點一次")
            return
        }
        skipJob?.cancel()
        loadJob?.cancel()
        retried = false
        _loop.value = null
        _current.value = song
        playback.setRepeatMode(RepeatMode.OFF)
        playback.setShuffleMode(false)
        applySetting(store.loadSetting(song.id))
        if (!separationWanted()) effects.releaseGuideVocal()
        remember(song)

        val alreadyLoaded = ctrl.currentMediaItem?.mediaId == song.id &&
            nowPlaying.currentVideo.value?.id == song.id && ctrl.playerError == null && !_loading.value
        if (alreadyLoaded) {
            ctrl.seekTo(0)
            ctrl.play()
        } else if (ctrl.currentMediaItem?.mediaId == song.id) {
            // 同一首但之前沒放成功：重新查網址，不能再呼叫 playSingleVideo（那會變成暫停）。
            ctrl.seekTo(0)
            load(song, fresh = true)
        } else {
            playback.playSingleVideo(song.toVideo())
            load(song, fresh = false)
        }
        prefetchNext()
    }

    private fun load(song: Song, fresh: Boolean) {
        loadJob = scope.launch {
            _loading.value = true
            try {
                // 等播放器真的換到這首，再把實際的影片網址交給它。
                withTimeoutOrNull(5_000) {
                    nowPlaying.currentVideo.first { it?.id == song.id }
                }
                val detail = detailOf(song, fresh)
                val streams = detail?.let {
                    selectStreams.selectStreams(it, preferences.videoQuality.value, preferences.audioQuality.value)
                }
                if (_current.value?.id != song.id) return@launch
                if (streams == null) {
                    playback.failPendingMediaItem(song.id, "no stream")
                    giveUp(song)
                    return@launch
                }
                playback.updateMediaItemWithFullInfo(song.id, streams)
                if (fresh) {
                    controller.value?.prepare()
                    controller.value?.play()
                }
            } finally {
                if (_current.value?.id == song.id) _loading.value = false
            }
        }
    }

    private suspend fun detailOf(song: Song, fresh: Boolean): VideoDetail? {
        val cached = details[song.id]
        if (!fresh && cached != null && SystemClock.elapsedRealtime() - cached.at < DETAIL_LIFE_MS) {
            return cached.detail
        }
        val detail = withContext(Dispatchers.IO) {
            videoRepository.fetchVideoDetail(song.toVideo()).getOrNull()
        } ?: return null
        details[song.id] = CachedDetail(detail, SystemClock.elapsedRealtime())
        if (details.size > 12) {
            details.minByOrNull { it.value.at }?.key?.let { details.remove(it) }
        }
        return detail
    }

    /** 先把下一首的網址查好，切歌才不用等。 */
    private fun prefetchNext() {
        val next = _queue.value.firstOrNull()?.song ?: return
        scope.launch { detailOf(next, fresh = false) }
    }

    private fun onError() {
        val song = _current.value ?: return
        if (_loading.value || skipJob?.isActive == true) return
        if (!retried) {
            retried = true
            load(song, fresh = true)
        } else {
            giveUp(song)
        }
    }

    private fun giveUp(song: Song) {
        if (skipJob?.isActive == true) return
        val hasNext = _queue.value.isNotEmpty()
        say(
            if (hasNext) "「${song.title}」放不出來，換下一首"
            else "「${song.title}」放不出來，請換一個版本，或檢查網路"
        )
        if (hasNext) {
            skipJob = scope.launch {
                delay(1_800)
                skipJob = null
                if (_current.value?.id == song.id) next()
            }
        }
    }

    private fun onEnded() {
        val ctrl = controller.value ?: return
        if (_autoNext.value && _queue.value.isNotEmpty()) {
            next()
        } else {
            ctrl.pause()
            ctrl.seekTo(0)
        }
    }

    fun next() {
        val entry = _queue.value.firstOrNull()
        if (entry == null) {
            say("後面沒有歌了，先點一首吧")
            return
        }
        playFromQueue(entry.uid)
    }

    fun togglePlay() {
        if (_current.value == null) {
            if (_queue.value.isNotEmpty()) next() else say("先點一首歌")
            return
        }
        playback.playPause()
    }

    fun restart() = playback.seekTo(0)

    fun seekTo(ms: Long) = playback.seekTo(ms)

    fun seekBy(ms: Long) = playback.seekBy(ms)

    // ---------- 練唱：重複同一段 ----------

    fun tapLoop() {
        val position = controller.value?.currentPosition ?: return
        if (_current.value == null) return
        val area = _loop.value
        _loop.value = when {
            area == null -> Loop(position, null)
            area.endMs == null && position > area.startMs + 1_000 -> area.copy(endMs = position)
            else -> null
        }
    }

    // ---------- 調音 ----------

    fun changeKey(step: Int) = edit { it.copy(key = (it.key + step).coerceIn(-12, 12)) }

    fun resetKey() = edit { it.copy(key = 0) }

    fun changeTempo(step: Int) = edit { it.copy(tempo = (it.tempo + step).coerceIn(60, 150)) }

    fun resetTempo() = edit { it.copy(tempo = 100) }

    fun setChannel(mode: ChannelMode) = edit { it.copy(channel = mode) }

    fun setVocal(mode: VocalMode) {
        if (mode != VocalMode.ORIGINAL && !vocalSupported.value) {
            say("這台平板不支援 AI 去人聲，可以改用左、右聲道")
            return
        }
        if (mode != VocalMode.ORIGINAL && !effects.isGuideVocalWarm && isPlaying.value) {
            say("正在準備「${mode.label}」，約 2 秒後切換，音樂不會停")
        }
        edit { it.copy(vocal = mode) }
    }

    /** 拖動時只改聲音，放開才存檔。 */
    fun setGuide(percent: Int, save: Boolean) {
        val changed = _setting.value.copy(guide = percent.coerceIn(5, 90))
        applySetting(changed)
        if (save) _current.value?.let { store.saveSetting(it.id, changed) }
    }

    private fun edit(change: (SongSetting) -> SongSetting) {
        val changed = change(_setting.value)
        applySetting(changed)
        _current.value?.let { store.saveSetting(it.id, changed) }
    }

    private fun applySetting(value: SongSetting) {
        val old = _setting.value
        _setting.value = value
        if (old.key != value.key || !effectsApplied) effects.setKey(value.key)
        if (old.tempo != value.tempo || !effectsApplied) effects.setTempoPercent(value.tempo)
        effects.setChannelMode(value.channel)
        effects.setGuideVocal(
            separate = value.vocal != VocalMode.ORIGINAL,
            vocalLevel = if (value.vocal == VocalMode.GUIDE) value.guide / 100f else 0f
        )
        effectsApplied = true
    }

    private var effectsApplied = false

    // ---------- 前景、背景、音樂模式 ----------

    fun onShown() {
        foreground = true
        if (suspended) {
            suspended = false
            effectsApplied = false
            val video = nowPlaying.currentVideo.value
            if (video?.id != _current.value?.id) {
                _loop.value = null
                _current.value = video?.let { Song.from(it) }
                _setting.value = video?.let { store.loadSetting(it.id) } ?: SongSetting()
            }
        }
        applySetting(_setting.value)
    }

    fun onHidden() {
        foreground = false
    }

    fun enterMusicMode() {
        suspended = true
        loadJob?.cancel()
        skipJob?.cancel()
        _loading.value = false
    }

    // ---------- 提示 ----------

    fun say(text: String) {
        messageJob?.cancel()
        _message.value = text
        messageJob = scope.launch {
            delay(3_500)
            _message.value = null
        }
    }

    private companion object {
        const val DETAIL_LIFE_MS = 60 * 60 * 1000L
    }
}

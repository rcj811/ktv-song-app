package com.rcj811.ktv

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

private enum class Tab { SEARCH, QUEUE, FAVORITES, HISTORY }

/** 右側點歌台。 */
@Composable
fun Panel(
    viewModel: KtvViewModel,
    version: String,
    onMusicMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val engine = viewModel.engine
    val queue by engine.queue.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.SEARCH) }
    var showRemote by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier.background(Ktv.Panel).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier.weight(1f)) {
                Text("歡唱點歌台", color = Ktv.Text, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1)
                Text("v$version", color = Ktv.Soft, fontSize = 13.sp)
            }
            IconTap(R.drawable.ktv_phone, "用手機點歌", background = Ktv.Raised) { showRemote = true }
            IconTap(R.drawable.ktv_music, "音樂模式", background = Ktv.Raised, onClick = onMusicMode)
        }
        Choices(
            listOf(
                Tab.SEARCH to "點歌",
                Tab.QUEUE to if (queue.isEmpty()) "待唱" else "待唱 ${queue.size}",
                Tab.FAVORITES to "最愛",
                Tab.HISTORY to "唱過"
            ),
            tab,
            Modifier.fillMaxWidth()
        ) { tab = it }

        Crossfade(tab, label = "tab", modifier = Modifier.weight(1f)) { shown ->
            when (shown) {
                Tab.SEARCH -> SearchTab(viewModel)
                Tab.QUEUE -> QueueTab(engine, queue)
                Tab.FAVORITES -> FavoritesTab(engine)
                Tab.HISTORY -> HistoryTab(engine)
            }
        }
    }

    if (showRemote) RemoteDialog(viewModel.remote) { showRemote = false }
}

/** 按下後原地變成打勾，不用離開清單就知道點到了。 */
@Composable
private fun AddButtons(engine: KtvEngine, song: Song) {
    var added by remember(song.id) { mutableIntStateOf(0) }
    LaunchedEffect(added) {
        if (added > 0) {
            delay(1_500)
            added = 0
        }
    }
    IconTap(R.drawable.ktv_insert, "插播：下一首就唱") { engine.addNext(song); added++ }
    IconTap(
        if (added > 0) R.drawable.ktv_check else R.drawable.ktv_plus,
        "加到待唱",
        tint = Ktv.OnAmber,
        background = Ktv.Amber
    ) { engine.add(song); added++ }
}

@Composable
private fun SearchTab(viewModel: KtvViewModel) {
    val engine = viewModel.engine
    val text by viewModel.text.collectAsStateWithLifecycle()
    val kind by viewModel.kind.collectAsStateWithLifecycle()
    val state by viewModel.search.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current

    fun go(value: String = text) {
        focus.clearFocus()
        viewModel.submit(value)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = viewModel::type,
            placeholder = { Text("歌名或歌手") },
            singleLine = true,
            shape = Round,
            leadingIcon = { Icon(painterResource(R.drawable.ktv_search), null, Modifier.size(20.dp)) },
            trailingIcon = {
                if (text.isNotEmpty()) IconTap(R.drawable.ktv_close, "清除") { viewModel.clearSearch() }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { go() }),
            modifier = Modifier.fillMaxWidth()
        )
        Choices(SearchKind.entries.map { it to it.label }, kind, Modifier.fillMaxWidth()) { viewModel.choose(it) }

        when {
            text != state.searched && suggestions.isNotEmpty() -> LazyColumn(Modifier.fillMaxSize()) {
                items(suggestions.distinct()) { word ->
                    Text(
                        word, color = Ktv.Text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().clip(Round).clickable { go(word) }
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                    )
                }
            }
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Ktv.Amber)
            }
            state.failed -> Column {
                EmptyNote("搜尋不到 YouTube", "請檢查網路後再試一次。")
                TextTap("再搜尋一次", Modifier.padding(horizontal = 24.dp)) { go(state.searched) }
            }
            state.searched.isBlank() -> EmptyNote(
                "輸入歌名開始點歌",
                "「KTV 伴奏」會找有字幕的伴奏版。找不到伴奏時，改選「原唱 MV」，再把人聲切到「帶唱」或「純伴奏」。"
            )
            state.songs.isEmpty() -> EmptyNote("沒有找到「${state.searched}」", "換個寫法，或改選「全部」再找一次。")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(state.songs, key = { it.id }) { song ->
                    SongRow(song, "${formatSeconds(song.seconds)}　${song.singer}", onClick = { engine.add(song) }) {
                        AddButtons(engine, song)
                    }
                }
                if (state.hasMore) {
                    item(key = "more") {
                        LaunchedEffect(state.songs.size) { viewModel.loadMore() }
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Ktv.Amber, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueTab(engine: KtvEngine, queue: List<QueueEntry>) {
    val autoNext by engine.autoNext.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("唱完自動接下一首", color = Ktv.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = autoNext,
                onCheckedChange = engine::setAutoNext,
                colors = SwitchDefaults.colors(checkedTrackColor = Ktv.Amber, checkedThumbColor = Ktv.OnAmber)
            )
            IconTap(R.drawable.ktv_shuffle, "打亂順序", enabled = queue.size > 1) { engine.shuffleQueue() }
            IconTap(R.drawable.ktv_trash, "清空待唱", enabled = queue.isNotEmpty()) { engine.clearQueue() }
        }
        if (queue.isEmpty()) {
            EmptyNote("待唱清單是空的", "到「點歌」搜尋，或讓朋友用手機掃碼點歌。")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(queue, key = { _, entry -> entry.uid }) { index, entry ->
                    val song = entry.song
                    SongRow(
                        song,
                        if (song.by.isNotBlank()) "${song.by} 點的" else formatSeconds(song.seconds),
                        modifier = Modifier.animateItem(),
                        leading = "${index + 1}",
                        onClick = { engine.playFromQueue(entry.uid) }
                    ) {
                        IconTap(R.drawable.ktv_top, "移到最前面", enabled = index > 0) { engine.moveToTop(entry.uid) }
                        IconTap(R.drawable.ktv_down, "往後移", enabled = index < queue.lastIndex) {
                            engine.move(entry.uid, 1)
                        }
                        IconTap(R.drawable.ktv_close, "刪除") { engine.remove(entry.uid) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoritesTab(engine: KtvEngine) {
    val favorites by engine.favorites.collectAsStateWithLifecycle()
    if (favorites.isEmpty()) {
        EmptyNote("還沒有最愛的歌", "唱歌時按愛心，常唱的歌就會留在這裡。")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(favorites, key = { it.id }) { song ->
            SongRow(song, song.singer, onClick = { engine.add(song) }) {
                IconTap(R.drawable.ktv_heart_on, "從最愛移除", tint = Ktv.Amber) { engine.toggleFavorite(song) }
                AddButtons(engine, song)
            }
        }
    }
}

@Composable
private fun HistoryTab(engine: KtvEngine) {
    val history by engine.history.collectAsStateWithLifecycle()
    var byTimes by rememberSaveable { mutableStateOf(false) }
    if (history.isEmpty()) {
        EmptyNote("還沒有唱過的歌", "唱過的歌和次數會自動記在這裡。")
        return
    }
    val shown = if (byTimes) history.sortedByDescending { it.times } else history
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choices(listOf(false to "最近唱的", true to "最常唱的"), byTimes, Modifier.weight(1f)) { byTimes = it }
            IconTap(R.drawable.ktv_trash, "清除唱過的紀錄") { engine.clearHistory() }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.song.id }) { record ->
                SongRow(record.song, "唱過 ${record.times} 次", onClick = { engine.add(record.song) }) {
                    AddButtons(engine, record.song)
                }
            }
        }
    }
}

@Composable
private fun RemoteDialog(remote: RemoteServer, onClose: () -> Unit) {
    val address by remote.address.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { remote.start() }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.clip(Round).background(Ktv.Panel).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("用手機點歌", color = Ktv.Text, fontSize = 28.sp, fontWeight = FontWeight.Black)
            val url = address
            if (url == null) {
                Text("正在開啟。平板要先連上 Wi-Fi。", color = Ktv.Soft, fontSize = 16.sp, lineHeight = 27.sp)
            } else {
                val code = remember(url) { qrBitmap(url).asImageBitmap() }
                Image(
                    code, "手機點歌的 QR Code",
                    Modifier.size(260.dp).clip(Round).align(Alignment.CenterHorizontally)
                )
                Text(
                    "朋友的手機連同一個 Wi-Fi，用相機掃一下就能點歌、切歌、升降 Key，不用裝 App。",
                    color = Ktv.Soft, fontSize = 16.sp, lineHeight = 27.sp
                )
                Text(url, color = Ktv.Soft, fontSize = 14.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextTap("停止手機點歌", Modifier.weight(1f)) { remote.stop(); onClose() }
                TextTap("繼續唱歌", Modifier.weight(1f), strong = true, onClick = onClose)
            }
        }
    }
}

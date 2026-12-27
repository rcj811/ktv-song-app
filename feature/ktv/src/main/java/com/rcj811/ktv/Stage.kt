package com.rcj811.ktv

import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.media.audio.ChannelMode
import kotlinx.coroutines.delay

/** 影片本體。放在 movableContentOf 裡，進出全螢幕不會重來。 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoSurface(engine: KtvEngine, modifier: Modifier = Modifier) {
    val controller by engine.controller.collectAsStateWithLifecycle()
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                keepScreenOn = true
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setBackgroundColor(AndroidColor.BLACK)
                setShutterBackgroundColor(AndroidColor.BLACK)
            }
        },
        update = { view -> if (view.player != controller) view.player = controller },
        modifier = modifier
    )
}

private class Clock(val position: Long, val duration: Long)

@Composable
private fun rememberClock(engine: KtvEngine): Clock {
    val controller by engine.controller.collectAsStateWithLifecycle()
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    LaunchedEffect(controller) {
        while (true) {
            position = controller?.currentPosition ?: 0L
            duration = controller?.duration?.takeIf { it > 0 } ?: 0L
            delay(300)
        }
    }
    return Clock(position, duration)
}

/** 影片加上輕點後出現的控制列。 */
@Composable
fun Stage(
    engine: KtvEngine,
    fullscreen: Boolean,
    onFullscreen: (Boolean) -> Unit,
    video: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier
) {
    val current by engine.current.collectAsStateWithLifecycle()
    val loading by engine.loading.collectAsStateWithLifecycle()
    val playing by engine.isPlaying.collectAsStateWithLifecycle()
    val setting by engine.setting.collectAsStateWithLifecycle()
    val queue by engine.queue.collectAsStateWithLifecycle()
    val autoNext by engine.autoNext.collectAsStateWithLifecycle()
    val clock = rememberClock(engine)
    var shown by remember { mutableStateOf(false) }
    var touched by remember { mutableIntStateOf(0) }

    LaunchedEffect(shown, touched, playing) {
        if (shown && playing) {
            delay(5_000)
            shown = false
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "顯示或隱藏控制列"
            ) { shown = !shown }
    ) {
        video(Modifier.fillMaxSize())

        if (current == null) {
            Column(Modifier.align(Alignment.CenterStart).padding(32.dp)) {
                Text("今天想唱什麼？", color = Ktv.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text(
                    "搜尋歌名或歌手，點一下就開始唱。",
                    color = Ktv.Soft, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        if (loading) CircularProgressIndicator(color = Ktv.Amber, modifier = Modifier.align(Alignment.Center))

        // 快唱完時預告下一首。
        val left = clock.duration - clock.position
        val next = queue.firstOrNull()?.song
        AnimatedVisibility(
            visible = current != null && next != null && autoNext && clock.duration > 60_000 && left in 1L..15_000L,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
        ) {
            Text(
                "下一首：${next?.title.orEmpty()}" + (next?.by?.ifBlank { null }?.let { "（$it 點的）" } ?: ""),
                color = Ktv.Text,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(Round)
                    .background(Ktv.Room.copy(alpha = 0.88f))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }

        AnimatedVisibility(
            visible = shown && current != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Ktv.Room.copy(alpha = 0.88f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { touched++ }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTap(R.drawable.ktv_replay, "重唱") { touched++; engine.restart() }
                IconTap(
                    if (playing) R.drawable.ktv_pause else R.drawable.ktv_play,
                    if (playing) "暫停" else "播放"
                ) { touched++; engine.togglePlay() }
                IconTap(R.drawable.ktv_skip, "切歌") { touched++; engine.next() }
                if (fullscreen) {
                    Spacer(Modifier.width(16.dp))
                    IconTap(R.drawable.ktv_minus, "降半音") { touched++; engine.changeKey(-1) }
                    Text(
                        "Key ${formatKey(setting.key)}",
                        color = Ktv.Amber, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, modifier = Modifier.width(88.dp)
                    )
                    IconTap(R.drawable.ktv_plus, "升半音") { touched++; engine.changeKey(1) }
                    Spacer(Modifier.width(16.dp))
                    Choices(
                        VocalMode.entries.map { it to it.label },
                        setting.vocal,
                        Modifier.width(280.dp)
                    ) { touched++; engine.setVocal(it) }
                }
                Spacer(Modifier.weight(1f))
                IconTap(
                    if (fullscreen) R.drawable.ktv_exit else R.drawable.ktv_full,
                    if (fullscreen) "離開全螢幕" else "全螢幕"
                ) { onFullscreen(!fullscreen) }
            }
        }
    }
}

/** 歌名、進度、播放鍵。 */
@Composable
fun Transport(engine: KtvEngine, onFullscreen: () -> Unit, modifier: Modifier = Modifier) {
    val current by engine.current.collectAsStateWithLifecycle()
    val playing by engine.isPlaying.collectAsStateWithLifecycle()
    val queue by engine.queue.collectAsStateWithLifecycle()
    val favorites by engine.favorites.collectAsStateWithLifecycle()
    val loop by engine.loop.collectAsStateWithLifecycle()
    val clock = rememberClock(engine)
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val song = current ?: return

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    song.title, color = Ktv.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val next = queue.firstOrNull()?.song
                Text(
                    if (next != null) "下一首：${next.title}" else "後面還沒有點歌",
                    color = Ktv.Soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            val liked = favorites.any { it.id == song.id }
            IconTap(
                if (liked) R.drawable.ktv_heart_on else R.drawable.ktv_heart,
                if (liked) "從最愛移除" else "加到最愛",
                tint = if (liked) Ktv.Amber else Ktv.Text
            ) { engine.toggleFavorite(song) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val total = clock.duration.coerceAtLeast(1L).toFloat()
            val value = if (dragging) dragValue else clock.position.toFloat().coerceIn(0f, total)
            Text(formatSeconds(value.toLong() / 1000), color = Ktv.Soft, fontSize = 14.sp)
            Slider(
                value = value.coerceIn(0f, total),
                onValueChange = { dragging = true; dragValue = it },
                onValueChangeFinished = { engine.seekTo(dragValue.toLong()); dragging = false },
                valueRange = 0f..total,
                enabled = clock.duration > 0,
                colors = sliderColors(),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
                    .semantics { contentDescription = "播放進度" }
            )
            Text(formatSeconds(clock.duration / 1000), color = Ktv.Soft, fontSize = 14.sp)
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconTap(R.drawable.ktv_replay, "重唱", background = Ktv.Raised) { engine.restart() }
            TextTap(
                if (playing) "暫停" else "播放",
                icon = if (playing) R.drawable.ktv_pause else R.drawable.ktv_play,
                modifier = Modifier.weight(1f)
            ) { engine.togglePlay() }
            TextTap("切歌", icon = R.drawable.ktv_skip, strong = true, modifier = Modifier.weight(1f)) { engine.next() }
            IconTap(
                R.drawable.ktv_loop,
                when {
                    loop == null -> "練唱：設定重複段落的起點"
                    loop?.endMs == null -> "練唱：設定重複段落的終點"
                    else -> "停止重複這一段"
                },
                background = if (loop != null) Ktv.Amber else Ktv.Raised,
                tint = if (loop != null) Ktv.OnAmber else Ktv.Text
            ) { engine.tapLoop() }
            IconTap(R.drawable.ktv_full, "全螢幕", background = Ktv.Raised, onClick = onFullscreen)
        }
        loop?.let { area ->
            val end = area.endMs
            Text(
                if (end == null) "練唱起點 ${formatSeconds(area.startMs / 1000)}，唱到終點時再按一次重複鍵"
                else "重複 ${formatSeconds(area.startMs / 1000)} 到 ${formatSeconds(end / 1000)}，再按一次停止",
                color = Ktv.Amber, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
fun sliderColors() = SliderDefaults.colors(
    thumbColor = Ktv.Amber,
    activeTrackColor = Ktv.Amber,
    inactiveTrackColor = Ktv.Line
)

/** 調音台：Key、帶唱、速度、左右聲道。 */
@Composable
fun Mixer(engine: KtvEngine, modifier: Modifier = Modifier) {
    val setting by engine.setting.collectAsStateWithLifecycle()
    val supported by engine.vocalSupported.collectAsStateWithLifecycle()

    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Key")
            IconTap(R.drawable.ktv_minus, "降半音", background = Ktv.Raised) { engine.changeKey(-1) }
            Text(
                formatKey(setting.key), color = Ktv.Amber, fontSize = 40.sp, fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f)
            )
            IconTap(R.drawable.ktv_plus, "升半音", background = Ktv.Raised) { engine.changeKey(1) }
            TextTap("原調") { engine.resetKey() }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("人聲")
            Choices(VocalMode.entries.map { it to it.label }, setting.vocal, Modifier.weight(1f)) {
                engine.setVocal(it)
            }
        }
        if (setting.vocal == VocalMode.GUIDE) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("帶唱音量")
                Slider(
                    value = setting.guide.toFloat(),
                    onValueChange = { engine.setGuide(it.toInt(), save = false) },
                    onValueChangeFinished = { engine.setGuide(setting.guide, save = true) },
                    valueRange = 5f..90f,
                    colors = sliderColors(),
                    modifier = Modifier.weight(1f).semantics { contentDescription = "帶唱音量" }
                )
                Text(
                    "${setting.guide}%", color = Ktv.Text, fontSize = 16.sp,
                    textAlign = TextAlign.End, modifier = Modifier.width(48.dp)
                )
            }
        }
        if (!supported) {
            Text(
                "這台平板不支援 AI 去人聲，請改用下面的左、右聲道切換導唱。",
                color = Ktv.Soft, fontSize = 14.sp, lineHeight = 22.sp
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("聲道")
            Choices(
                listOf(ChannelMode.STEREO to "立體聲", ChannelMode.LEFT to "左聲道", ChannelMode.RIGHT to "右聲道"),
                setting.channel,
                Modifier.weight(1f)
            ) { engine.setChannel(it) }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("速度")
            IconTap(R.drawable.ktv_minus, "放慢", background = Ktv.Raised) { engine.changeTempo(-5) }
            Text(
                "${setting.tempo}%", color = Ktv.Text, fontSize = 20.sp,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
            )
            IconTap(R.drawable.ktv_plus, "加快", background = Ktv.Raised) { engine.changeTempo(5) }
            TextTap("原速") { engine.resetTempo() }
        }
        Text("這首歌的調整會記住，下次點自動套用。", color = Ktv.Soft, fontSize = 14.sp)
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = Ktv.Soft, fontSize = 15.sp, maxLines = 1, modifier = Modifier.width(68.dp))
}

package com.rcj811.ktv

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun KtvScreen(onMusicMode: () -> Unit) = KtvTheme {
    val viewModel = hiltViewModel<KtvViewModel>()
    val engine = viewModel.engine
    val message by engine.message.collectAsStateWithLifecycle()
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var mixerOpen by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty()
    }
    val video = remember(engine) {
        movableContentOf<Modifier> { modifier -> VideoSurface(engine, modifier) }
    }

    LaunchedEffect(fullscreen) {
        val window = context.findActivity()?.window ?: return@LaunchedEffect
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (fullscreen) bars.hide(WindowInsetsCompat.Type.systemBars())
        else bars.show(WindowInsetsCompat.Type.systemBars())
    }
    BackHandler(fullscreen) { fullscreen = false }

    BoxWithConstraints(Modifier.fillMaxSize().background(Ktv.Room)) {
        val wide = maxWidth >= 720.dp && maxWidth > maxHeight
        when {
            fullscreen -> Stage(engine, true, { fullscreen = it }, video, Modifier.fillMaxSize())

            wide -> Row(Modifier.fillMaxSize()) {
                // 影片固定在上面，用掉剩下的高度；下面的控制永遠看得到。
                val tall = this@BoxWithConstraints.maxHeight >= 600.dp
                Column(Modifier.weight(1.35f).fillMaxHeight()) {
                    Stage(
                        engine, false, { fullscreen = it }, video,
                        Modifier.fillMaxWidth().weight(1f)
                    )
                    val controls: @Composable () -> Unit = {
                        Transport(engine, { fullscreen = true }, Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp))
                        Mixer(engine, true, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp))
                    }
                    if (tall) {
                        controls()
                    } else {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { controls() }
                    }
                }
                Panel(viewModel, version, onMusicMode, Modifier.weight(1f).fillMaxHeight())
            }

            else -> Column(Modifier.fillMaxSize()) {
                Stage(
                    engine, false, { fullscreen = it }, video,
                    Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                )
                Transport(engine, { fullscreen = true }, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                TextTap(
                    if (mixerOpen) "回到點歌" else "調 Key、帶唱、速度",
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    icon = if (mixerOpen) R.drawable.ktv_queue else R.drawable.ktv_mic
                ) { mixerOpen = !mixerOpen }
                if (mixerOpen) {
                    Mixer(engine, false, Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp))
                } else {
                    Panel(viewModel, version, onMusicMode, Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp))
                }
            }
        }

        AnimatedVisibility(
            visible = message != null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomStart).padding(24.dp)
        ) {
            var last by remember { mutableStateOf("") }
            message?.let { last = it }
            Box(
                Modifier.clip(Round).background(Ktv.Text).padding(horizontal = 20.dp, vertical = 14.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            ) {
                Text(last, color = Color(0xFF15100D), fontSize = 16.sp)
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

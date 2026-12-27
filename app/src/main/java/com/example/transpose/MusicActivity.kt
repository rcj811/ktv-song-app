package com.example.transpose

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.main.MainScreen
import com.example.ui.theme.TransposeTheme
import com.rcj811.ktv.KtvEngine
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** 音樂模式：保留 Transpose 原本的排行榜、歌單、本機檔案和音效。 */
@AndroidEntryPoint
class MusicActivity : ComponentActivity() {

    @Inject
    lateinit var engine: KtvEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine.enterMusicMode()
        setContent {
            TransposeTheme {
                MainScreen()
            }
        }
    }
}

package com.example.transpose

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.rcj811.ktv.KtvEngine
import com.rcj811.ktv.KtvScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** 點歌台主畫面。 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var engine: KtvEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KtvScreen(onMusicMode = { startActivity(Intent(this, MusicActivity::class.java)) })
        }
    }

    override fun onStart() {
        super.onStart()
        engine.onShown()
    }

    override fun onStop() {
        engine.onHidden()
        super.onStop()
    }
}

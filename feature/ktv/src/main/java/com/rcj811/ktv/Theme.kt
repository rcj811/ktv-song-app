package com.rcj811.ktv

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 設計規格見 docs/design/DESIGN.md：包廂裡的暖黑、點唱機的琥珀燈。 */
object Ktv {
    val Room = Color(0xFF15100D)
    val Panel = Color(0xFF211914)
    val Raised = Color(0xFF30251D)
    val Line = Color(0xFF49392D)
    val Text = Color(0xFFFBF3E9)
    val Soft = Color(0xFFC7B5A3)
    val Amber = Color(0xFFFFB547)
    val OnAmber = Color(0xFF2B1A00)
    val Red = Color(0xFFFF8A73)
}

@Composable
fun KtvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Ktv.Amber,
            onPrimary = Ktv.OnAmber,
            background = Ktv.Room,
            onBackground = Ktv.Text,
            surface = Ktv.Panel,
            onSurface = Ktv.Text,
            surfaceVariant = Ktv.Raised,
            onSurfaceVariant = Ktv.Soft,
            outline = Ktv.Line,
            error = Ktv.Red
        ),
        content = content
    )
}

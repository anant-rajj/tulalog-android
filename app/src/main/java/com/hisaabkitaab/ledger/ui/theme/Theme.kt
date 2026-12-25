package com.hisaabkitaab.ledger.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val TulaPrimary = Color(0xFF0F4C5C)
val TulaPrimaryDark = Color(0xFF0A3642)
val TulaPrimaryLight = Color(0xFFE6F0F3)
val TulaGaveRed = Color(0xFFDC2626)
val TulaGaveBg = Color(0xFFFEF2F2)
val TulaGotGreen = Color(0xFF16A34A)
val TulaGotBg = Color(0xFFF0FDF4)
val TulaBg = Color(0xFFF2F5F7)
val TulaText = Color(0xFF0F172A)
val TulaMuted = Color(0xFF64748B)
val TulaBorder = Color(0xFFE2E8F0)

private val TulaColorScheme = lightColorScheme(
    primary = TulaPrimary,
    onPrimary = Color.White,
    secondary = TulaGotGreen,
    error = TulaGaveRed,
    background = TulaBg,
    surface = Color.White,
    onBackground = TulaText,
    onSurface = TulaText
)

@Composable
fun HisaabKitaabTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TulaColorScheme,
        content = content
    )
}

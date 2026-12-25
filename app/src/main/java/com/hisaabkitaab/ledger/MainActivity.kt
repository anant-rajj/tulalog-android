package com.hisaabkitaab.ledger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hisaabkitaab.ledger.ui.HisaabKitaabNavHost
import com.hisaabkitaab.ledger.ui.HisaabKitaabViewModel
import com.hisaabkitaab.ledger.ui.theme.TulaBg
import com.hisaabkitaab.ledger.ui.theme.HisaabKitaabTheme
import com.hisaabkitaab.ledger.ui.theme.TulaPrimary

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(TulaPrimary.toArgb()),
            navigationBarStyle = SystemBarStyle.light(Color.White.toArgb(), Color.White.toArgb())
        )
        super.onCreate(savedInstanceState)
        val app = application as HisaabKitaabApp
        setContent {
            HisaabKitaabTheme {
                // Keep header color behind status bar, and inset all UI clear of
                // the top status bar, bottom navigation bar, and soft keyboard.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(TulaPrimary)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(TulaBg)) {
                        val vm: HisaabKitaabViewModel = viewModel(
                            factory = HisaabKitaabViewModel.Factory(app, app.database)
                        )
                        HisaabKitaabNavHost(vm = vm)
                    }
                }
            }
        }
    }
}

package com.tulalog.ledger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tulalog.ledger.ui.TulaLogNavHost
import com.tulalog.ledger.ui.TulaLogViewModel
import com.tulalog.ledger.ui.theme.TulaLogTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as TulaLogApp
        setContent {
            TulaLogTheme {
                val vm: TulaLogViewModel = viewModel(
                    factory = TulaLogViewModel.Factory(app, app.database)
                )
                TulaLogNavHost(vm = vm)
            }
        }
    }
}

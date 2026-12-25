package com.tulalog.ledger

import android.app.Application
import com.tulalog.ledger.data.TulaLogDatabase

class TulaLogApp : Application() {
    val database: TulaLogDatabase by lazy {
        TulaLogDatabase.getInstance(this)
    }
}

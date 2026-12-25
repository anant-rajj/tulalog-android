package com.hisaabkitaab.ledger

import android.app.Application
import com.hisaabkitaab.ledger.data.HisaabKitaabDatabase

class HisaabKitaabApp : Application() {
    val database: HisaabKitaabDatabase by lazy {
        HisaabKitaabDatabase.getInstance(this)
    }
}

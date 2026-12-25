package com.hisaabkitaab.ledger.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object Formatters {
    private val indiaLocale = Locale("en", "IN")
    private val inrFormat: NumberFormat = NumberFormat.getCurrencyInstance(indiaLocale).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 0
    }

    fun formatInr(paise: Long): String {
        val rupees = abs(paise) / 100.0
        return inrFormat.format(rupees)
    }

    fun formatDateTime(millis: Long): String {
        val sdf = SimpleDateFormat("dd MMM yy • hh:mm a", indiaLocale)
        return sdf.format(Date(millis))
    }

    fun formatDayHeader(millis: Long): String {
        val sdf = SimpleDateFormat("dd MMM yy", indiaLocale)
        return sdf.format(Date(millis))
    }

    fun normalizeIndiaDigits(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.length == 10 -> "91$digits"
            digits.length == 12 && digits.startsWith("91") -> digits
            else -> digits
        }
    }

    fun displayPhone(raw: String): String {
        val d = normalizeIndiaDigits(raw)
        return if (d.length == 12 && d.startsWith("91")) {
            "+91 ${d.substring(2, 7)} ${d.substring(7)}"
        } else raw
    }

    fun formatDuration(sec: Long): String {
        if (sec <= 0L) return "Audio"
        val m = sec / 60
        val s = sec % 60
        return "%d:%02d".format(m, s)
    }
}

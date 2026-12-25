package com.hisaabkitaab.ledger.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object IntentHelpers {
    fun openDialer(context: Context, phone: String) {
        val digits = Formatters.normalizeIndiaDigits(phone)
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+$digits"))
        runCatching { context.startActivity(intent) }
            .onFailure { Toast.makeText(context, "Dialer unavailable", Toast.LENGTH_SHORT).show() }
    }

    fun openSmsComposer(context: Context, phone: String, body: String) {
        val digits = Formatters.normalizeIndiaDigits(phone)
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:+$digits")).apply {
            putExtra("sms_body", body)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { Toast.makeText(context, "SMS app unavailable", Toast.LENGTH_SHORT).show() }
    }

    fun openWhatsAppReminder(context: Context, phone: String, body: String) {
        val digits = Formatters.normalizeIndiaDigits(phone)
        val url = "https://wa.me/$digits?text=${Uri.encode(body)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        runCatching { context.startActivity(intent) }
            .onFailure { Toast.makeText(context, "WhatsApp not installed", Toast.LENGTH_SHORT).show() }
    }

    fun openAudioExternally(context: Context, contentUriString: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(contentUriString), "audio/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { Toast.makeText(context, "No audio player available", Toast.LENGTH_SHORT).show() }
    }
}

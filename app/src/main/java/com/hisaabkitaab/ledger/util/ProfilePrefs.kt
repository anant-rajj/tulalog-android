package com.hisaabkitaab.ledger.util

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ProfileSettings(
    val ownerName: String = "",
    val ownerPhone: String = "",
    val gaveTemplate: String = DEFAULT_GAVE,
    val gotTemplate: String = DEFAULT_GOT,
    val reminderTemplate: String = DEFAULT_REMINDER,
    val autoSendChannel: String = CHANNEL_WHATSAPP // "WHATSAPP", "SMS", "OFF"
) {
    companion object {
        const val CHANNEL_WHATSAPP = "WHATSAPP"
        const val CHANNEL_SMS = "SMS"
        const val CHANNEL_OFF = "OFF"

        const val DEFAULT_GAVE =
            "Hi {customer}, I gave you {amount}. New balance: {balance}. - {business}"
        const val DEFAULT_GOT =
            "Hi {customer}, I received {amount} from you. New balance: {balance}. Thank you! - {business}"
        const val DEFAULT_REMINDER =
            "Hi {customer}, friendly reminder that your balance with {business} is {balance}. Thank you!"
    }
}

object ProfilePrefs {
    private const val PREFS_NAME = "hisaabkitaab_prefs"
    private const val CUSTOMER_CHANNEL_PREFS = "hisaabkitaab_customer_channels"
    private const val KEY_NAME = "owner_name"
    private const val KEY_PHONE = "owner_phone"
    private const val KEY_GAVE = "msg_gave_template"
    private const val KEY_GOT = "msg_got_template"
    private const val KEY_REMINDER = "msg_reminder_template"
    private const val KEY_CHANNEL = "auto_send_channel"

    const val CUSTOMER_CHANNEL_ASK = "ASK"

    fun getCustomerChannel(context: Context, customerId: String): String {
        val p = context.getSharedPreferences(CUSTOMER_CHANNEL_PREFS, Context.MODE_PRIVATE)
        return p.getString(customerId, CUSTOMER_CHANNEL_ASK) ?: CUSTOMER_CHANNEL_ASK
    }

    fun setCustomerChannel(context: Context, customerId: String, channel: String) {
        val p = context.getSharedPreferences(CUSTOMER_CHANNEL_PREFS, Context.MODE_PRIVATE)
        if (channel == CUSTOMER_CHANNEL_ASK) {
            p.edit().remove(customerId).apply()
        } else {
            p.edit().putString(customerId, channel).apply()
        }
    }

    fun clearCustomerChannel(context: Context, customerId: String) {
        context.getSharedPreferences(CUSTOMER_CHANNEL_PREFS, Context.MODE_PRIVATE)
            .edit().remove(customerId).apply()
    }

    fun load(context: Context): ProfileSettings {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ProfileSettings(
            ownerName = p.getString(KEY_NAME, "") ?: "",
            ownerPhone = p.getString(KEY_PHONE, "") ?: "",
            gaveTemplate = p.getString(KEY_GAVE, ProfileSettings.DEFAULT_GAVE) ?: ProfileSettings.DEFAULT_GAVE,
            gotTemplate = p.getString(KEY_GOT, ProfileSettings.DEFAULT_GOT) ?: ProfileSettings.DEFAULT_GOT,
            reminderTemplate = p.getString(KEY_REMINDER, ProfileSettings.DEFAULT_REMINDER) ?: ProfileSettings.DEFAULT_REMINDER,
            autoSendChannel = p.getString(KEY_CHANNEL, ProfileSettings.CHANNEL_WHATSAPP) ?: ProfileSettings.CHANNEL_WHATSAPP
        )
    }

    fun save(context: Context, settings: ProfileSettings) {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        p.edit()
            .putString(KEY_NAME, settings.ownerName.trim())
            .putString(KEY_PHONE, settings.ownerPhone.filter { it.isDigit() }.takeLast(10))
            .putString(KEY_GAVE, settings.gaveTemplate.ifBlank { ProfileSettings.DEFAULT_GAVE })
            .putString(KEY_GOT, settings.gotTemplate.ifBlank { ProfileSettings.DEFAULT_GOT })
            .putString(KEY_REMINDER, settings.reminderTemplate.ifBlank { ProfileSettings.DEFAULT_REMINDER })
            .putString(KEY_CHANNEL, settings.autoSendChannel)
            .apply()
    }

    fun formatMessage(
        template: String,
        customerName: String,
        amountPaise: Long,
        balancePaise: Long,
        settings: ProfileSettings
    ): String {
        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date())
        val biz = settings.ownerName.ifBlank { "Hisaab Kitaab" }
        val phone = settings.ownerPhone.ifBlank { "" }
        return template
            .replace("{customer}", customerName)
            .replace("{amount}", Formatters.formatInr(amountPaise))
            .replace("{balance}", Formatters.formatInr(balancePaise))
            .replace("{business}", biz)
            .replace("{phone}", phone)
            .replace("{date}", dateStr)
    }
}

package com.hisaabkitaab.ledger.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

/**
 * Fires a local notification at 9:00 AM on a customer's scheduled collection date,
 * even when Hisaab Kitaab is closed.
 */
class CollectionReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_ID, 0)
        val name = intent.getStringExtra(EXTRA_NAME) ?: "Customer"
        val amount = intent.getStringExtra(EXTRA_AMOUNT) ?: ""
        val message = if (amount.isNotBlank()) {
            "Collection due today from $name ($amount)"
        } else {
            "Collection follow-up due today for $name"
        }
        ReminderNotifier.showReminder(
            context = context,
            id = id,
            title = "Payment Reminder: $name",
            message = message
        )
    }

    companion object {
        const val EXTRA_ID = "extra_id"
        const val EXTRA_NAME = "extra_name"
        const val EXTRA_AMOUNT = "extra_amount"
    }
}

object CollectionReminderScheduler {

    fun schedule(
        context: Context,
        customerId: String,
        customerName: String,
        amountFormatted: String,
        dateCal: Calendar,
        hourOfDay: Int = 9,
        minute: Int = 0
    ) {
        val mgr = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val trigger = (dateCal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (trigger.timeInMillis <= System.currentTimeMillis()) return

        val reqCode = customerId.hashCode()
        val intent = Intent(context, CollectionReminderReceiver::class.java).apply {
            putExtra(CollectionReminderReceiver.EXTRA_ID, reqCode)
            putExtra(CollectionReminderReceiver.EXTRA_NAME, customerName)
            putExtra(CollectionReminderReceiver.EXTRA_AMOUNT, amountFormatted)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        mgr.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.timeInMillis, pi)
    }

    fun cancel(context: Context, customerId: String) {
        val mgr = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, CollectionReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            customerId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        mgr.cancel(pi)
        pi.cancel()
    }
}

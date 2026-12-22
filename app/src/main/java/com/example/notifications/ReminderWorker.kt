package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.AppLanguage
import com.example.data.BillDatabase
import com.example.data.BillPreferences
import com.example.data.BillRecordEntity
import com.example.data.BillReminderEntity
import com.example.data.DateUtils
import kotlin.math.abs

class ReminderWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val customerId = inputData.getString(KEY_CUSTOMER_ID) ?: return Result.success()
        val expectedTriggerMillis = inputData.getLong(KEY_TRIGGER_MILLIS, 0L)

        val prefs = BillPreferences(appContext).getOnce()
        if (!prefs.remindersEnabled) return Result.success()

        val db = BillDatabase.getInstance(appContext)
        val reminder = db.billReminderDao().getByCustomerId(customerId) ?: return Result.success()
        if (!reminder.isActive) return Result.success()

        if (expectedTriggerMillis > 0L && abs(reminder.scheduledTriggerMillis - expectedTriggerMillis) > 60_000L) {
            return Result.success()
        }

        val latest = db.billDao().findLatestByCustomerId(customerId) ?: return Result.success()
        val today = DateUtils.todayEpochDay()

        if (!shouldNotifyCustomer(reminder, latest, today)) {
            return Result.success()
        }
        if (ReminderStateStore.wasNotifiedToday(appContext, customerId, today)) {
            return Result.success()
        }

        showReminderNotification(
            context = appContext,
            reminder = reminder,
            latestBill = latest,
            language = prefs.language,
            todayEpochDay = today
        )
        ReminderStateStore.markNotifiedToday(appContext, customerId, today)
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "bill_collect_reminders"
        const val KEY_CUSTOMER_ID = "customer_id"
        const val KEY_TRIGGER_MILLIS = "trigger_millis"
        const val EXTRA_CUSTOMER_ID = "extra_reminder_customer_id"
        const val TEST_NOTIFICATION_ID = 990001

        /**
         * Determines whether a customer should receive a bill collection reminder today.
         * Rule: If collected on 22 Dec, reminder fires from 21 Jan (nextCollectionEpochDay - 1) onward
         * until a newer paid bill is recorded. Unpaid bills (previousPaymentPaid == false) from prior days
         * are also flagged daily until marked paid.
         */
        fun shouldNotifyCustomer(
            reminder: BillReminderEntity,
            latestBill: BillRecordEntity,
            todayEpochDay: Long
        ): Boolean {
            if (!reminder.isActive) return false
            val newerPaidBillRecorded =
                latestBill.collectionDateEpochDay > reminder.lastCollectionEpochDay &&
                    latestBill.previousPaymentPaid
            if (newerPaidBillRecorded) return false

            val cycleReminderDue = reminder.reminderEpochDay <= todayEpochDay
            val previousUnpaidOverdue =
                !latestBill.previousPaymentPaid && latestBill.collectionDateEpochDay < todayEpochDay

            return cycleReminderDue || previousUnpaidOverdue
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Bill Collect Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Per-customer monthly bill collection reminders (1 day before next due date)"
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
        }

        fun hasNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun notificationIdForCustomer(customerId: String): Int {
            val raw = customerId.trim().uppercase().hashCode() and 0x7FFFFFFF
            return if (raw == 0 || raw == TEST_NOTIFICATION_ID) 100001 else raw
        }

        fun showReminderNotification(
            context: Context,
            reminder: BillReminderEntity,
            latestBill: BillRecordEntity,
            language: AppLanguage,
            todayEpochDay: Long = DateUtils.todayEpochDay()
        ): Boolean {
            if (!hasNotificationPermission(context)) return false
            ensureChannel(context)

            val amountFormatted = DateUtils.formatMoney(reminder.previousAmountMinor, language, true)
            val lastDateStr = DateUtils.formatDate(reminder.lastCollectionEpochDay, language)
            val nextDateStr = DateUtils.formatDate(reminder.nextCollectionEpochDay, language)
            val isUnpaid = !latestBill.previousPaymentPaid
            val daysPastDue = todayEpochDay - reminder.nextCollectionEpochDay

            val isBn = language == AppLanguage.BN
            val title = when {
                isUnpaid && isBn -> "বাকি বিল রিমাইন্ডার: ${reminder.customerName}"
                isUnpaid -> "Unpaid Bill: ${reminder.customerName}"
                daysPastDue > 0L && isBn -> "মেয়াদোত্তীর্ণ বিল: ${reminder.customerName}"
                daysPastDue > 0L -> "Overdue Bill: ${reminder.customerName}"
                daysPastDue == 0L && isBn -> "আজ বিল আদায়ের তারিখ: ${reminder.customerName}"
                daysPastDue == 0L -> "Bill Due Today: ${reminder.customerName}"
                isBn -> "বিল রিমাইন্ডার: ${reminder.customerName}"
                else -> "Bill Reminder: ${reminder.customerName}"
            }

            val summaryLine = if (isBn) {
                "${reminder.customerId} • ${reminder.address} • $amountFormatted"
            } else {
                "${reminder.customerId} • ${reminder.address} • $amountFormatted"
            }

            val statusLine = when {
                isUnpaid && isBn -> "সতর্কতা: এই গ্রাহকের পেমেন্ট 'না' (বাকি) হিসেবে চিহ্নিত আছে।"
                isUnpaid -> "Alert: This customer's payment is marked Unpaid (No)."
                daysPastDue > 0L && isBn -> "${DateUtils.formatNumber(daysPastDue.toInt(), language)} দিন পার হয়ে গেছে, এখনও নতুন বিল গ্রহণ করা হয়নি।"
                daysPastDue > 0L -> "$daysPastDue day(s) overdue — next month's bill has not been collected."
                daysPastDue == 0L && isBn -> "আজ এই গ্রাহকের পরবর্তী মাসের বিল আদায়ের তারিখ।"
                daysPastDue == 0L -> "Today is this customer's next monthly bill collection date."
                isBn -> "আগামীকাল ($nextDateStr) বিল আদায়ের শেষ দিন। এখনও বিল গ্রহণ করা হয়নি।"
                else -> "Next bill due tomorrow ($nextDateStr). Not collected yet."
            }

            val bodyText = if (isBn) {
                buildString {
                    append("গ্রাহক: ${reminder.customerName} (${reminder.customerId})\n")
                    append("ঠিকানা: ${reminder.address}\n")
                    append("বিলের পরিমাণ: $amountFormatted\n")
                    append("সর্বশেষ বিল গ্রহণ: $lastDateStr\n")
                    append("পরবর্তী নির্ধারিত তারিখ: $nextDateStr\n")
                    append(statusLine)
                }
            } else {
                buildString {
                    append("Customer: ${reminder.customerName} (${reminder.customerId})\n")
                    append("Address: ${reminder.address}\n")
                    append("Amount: $amountFormatted\n")
                    append("Last Collected: $lastDateStr\n")
                    append("Next Due Date: $nextDateStr\n")
                    append(statusLine)
                }
            }

            val notifId = notificationIdForCustomer(reminder.customerId)
            val tapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_CUSTOMER_ID, reminder.customerId)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notifId,
                tapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bill)
                .setContentTitle(title)
                .setContentText(summaryLine)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            return try {
                NotificationManagerCompat.from(context).notify(notifId, notification)
                true
            } catch (_: SecurityException) {
                false
            }
        }

        fun showTestNotification(context: Context, language: AppLanguage): Boolean {
            if (!hasNotificationPermission(context)) return false
            ensureChannel(context)

            val isBn = language == AppLanguage.BN
            val title = if (isBn) "Bill Collect টেস্ট নোটিফিকেশন" else "Bill Collect Test Notification"
            val shortText = if (isBn) {
                "নোটিফিকেশন চালু আছে! প্রতি গ্রাহকের নির্ধারিত তারিখে অ্যালার্ট পাবেন।"
            } else {
                "Notifications are active! Each customer will trigger an alert on due dates."
            }
            val bigText = if (isBn) {
                "নোটিফিকেশন সফলভাবে কাজ করছে।\nউদাহরণ: ২২ ডিসেম্বর কোনো গ্রাহকের বিল গ্রহণ করলে পরের মাসের ২১ জানুয়ারির মধ্যে বিল না পেলে স্বয়ংক্রিয়ভাবে নোটিফিকেশন পাবেন।"
            } else {
                "Notifications are working properly.\nExample: If a bill is collected on 22 Dec and not renewed by 21 Jan, you will receive an automatic alert for that customer."
            }

            val tapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                TEST_NOTIFICATION_ID,
                tapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bill)
                .setContentTitle(title)
                .setContentText(shortText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            return try {
                NotificationManagerCompat.from(context).notify(TEST_NOTIFICATION_ID, notification)
                true
            } catch (_: SecurityException) {
                false
            }
        }

        /**
         * Scans every active customer reminder and sends individual notifications for all
         * customers who are due, overdue, or have an unpaid previous payment.
         */
        suspend fun checkAndNotifyAllDueCustomers(
            context: Context,
            ignoreAlreadyNotifiedToday: Boolean = false
        ): Int {
            val prefs = BillPreferences(context).getOnce()
            if (!prefs.remindersEnabled || !hasNotificationPermission(context)) return 0

            val db = BillDatabase.getInstance(context)
            val reminders = db.billReminderDao().getAllRemindersOnce()
            val today = DateUtils.todayEpochDay()
            var sentCount = 0

            reminders.forEach { reminder ->
                if (!reminder.isActive) return@forEach
                val latest = db.billDao().findLatestByCustomerId(reminder.customerId) ?: return@forEach
                if (!shouldNotifyCustomer(reminder, latest, today)) return@forEach
                if (!ignoreAlreadyNotifiedToday &&
                    ReminderStateStore.wasNotifiedToday(context, reminder.customerId, today)
                ) {
                    return@forEach
                }

                val posted = showReminderNotification(
                    context = context,
                    reminder = reminder,
                    latestBill = latest,
                    language = prefs.language,
                    todayEpochDay = today
                )
                if (posted) {
                    ReminderStateStore.markNotifiedToday(context, reminder.customerId, today)
                    sentCount++
                }
            }
            return sentCount
        }
    }
}

class DailyReminderCheckWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        ReminderWorker.checkAndNotifyAllDueCustomers(
            context = appContext,
            ignoreAlreadyNotifiedToday = false
        )
        return Result.success()
    }
}

/**
 * Tracks the last epoch day each customer notification was delivered to prevent
 * repeated notifications within the same calendar day while repeating daily when overdue.
 */
object ReminderStateStore {
    private const val PREF_NAME = "bill_reminder_delivery_state"
    private const val KEY_PREFIX = "last_notified_"

    private fun key(customerId: String): String =
        KEY_PREFIX + customerId.trim().uppercase()

    fun wasNotifiedToday(context: Context, customerId: String, todayEpochDay: Long): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(key(customerId), -1L) == todayEpochDay
    }

    fun markNotifiedToday(context: Context, customerId: String, todayEpochDay: Long) {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(key(customerId), todayEpochDay).apply()
    }

    fun clearForCustomer(context: Context, customerId: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(key(customerId)).apply()
    }

    fun clearAll(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
    }
}

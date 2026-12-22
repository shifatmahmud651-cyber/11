package com.example.notifications

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.BillDatabase
import com.example.data.BillPreferences
import com.example.data.BillReminderEntity
import com.example.data.DateUtils
import java.util.Calendar
import java.util.concurrent.TimeUnit

object ReminderScheduler {
    private const val TAG_REMINDER = "bill_collect_reminder"
    private const val TAG_DAILY_CHECK = "bill_collect_daily_check"
    private const val DAILY_CHECK_WORK_NAME = "bill_collect_daily_overdue_check"

    private fun uniqueWorkName(customerId: String): String =
        "bill_reminder_${customerId.trim().uppercase()}"

    fun scheduleDailyOverdueCheck(context: Context, hour24: Int, minute: Int) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        val initialDelay = computeDelayUntilNextOccurrenceMillis(hour24, minute)

        val periodicRequest = PeriodicWorkRequestBuilder<DailyReminderCheckWorker>(
            24L,
            TimeUnit.HOURS
        )
            .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
            .addTag(TAG_DAILY_CHECK)
            .build()

        workManager.enqueueUniquePeriodicWork(
            DAILY_CHECK_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest
        )
    }

    private fun computeDelayUntilNextOccurrenceMillis(hour24: Int, minute: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour24.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= now.timeInMillis + 10_000L) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return (target.timeInMillis - now.timeInMillis).coerceAtLeast(15_000L)
    }

    fun scheduleReminder(context: Context, reminder: BillReminderEntity) {
        val appContext = context.applicationContext
        val workManager = WorkManager.getInstance(appContext)
        val name = uniqueWorkName(reminder.customerId)
        if (!reminder.isActive) {
            workManager.cancelUniqueWork(name)
            return
        }

        val now = System.currentTimeMillis()
        val today = DateUtils.todayEpochDay()
        val delayMillis = reminder.scheduledTriggerMillis - now

        // If already due or overdue today, do NOT drop it — run promptly if not yet notified today.
        if (delayMillis <= 0L) {
            if (ReminderStateStore.wasNotifiedToday(appContext, reminder.customerId, today)) {
                workManager.cancelUniqueWork(name)
                return
            }
            val immediateData = Data.Builder()
                .putString(ReminderWorker.KEY_CUSTOMER_ID, reminder.customerId)
                .putLong(ReminderWorker.KEY_TRIGGER_MILLIS, reminder.scheduledTriggerMillis)
                .build()
            val immediateRequest = OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(5L, TimeUnit.SECONDS)
                .setInputData(immediateData)
                .addTag(TAG_REMINDER)
                .build()
            workManager.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, immediateRequest)
            return
        }

        val safeDelay = delayMillis.coerceAtLeast(15_000L)
        val data = Data.Builder()
            .putString(ReminderWorker.KEY_CUSTOMER_ID, reminder.customerId)
            .putLong(ReminderWorker.KEY_TRIGGER_MILLIS, reminder.scheduledTriggerMillis)
            .build()

        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(safeDelay, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .addTag(TAG_REMINDER)
            .build()

        // ExistingWorkPolicy.REPLACE strictly prevents duplicate reminders for the same customer
        workManager.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelReminder(context: Context, customerId: String) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(uniqueWorkName(customerId))
    }

    fun cancelAllReminders(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.cancelAllWorkByTag(TAG_REMINDER)
        workManager.cancelAllWorkByTag(TAG_DAILY_CHECK)
        workManager.cancelUniqueWork(DAILY_CHECK_WORK_NAME)
    }

    suspend fun rescheduleAllActiveReminders(context: Context) {
        val appContext = context.applicationContext
        val prefs = BillPreferences(appContext).getOnce()
        val reminderDao = BillDatabase.getInstance(appContext).billReminderDao()

        if (!prefs.remindersEnabled) {
            cancelAllReminders(appContext)
            return
        }

        scheduleDailyOverdueCheck(appContext, prefs.reminderHour, prefs.reminderMinute)

        val allReminders = reminderDao.getAllRemindersOnce()
        allReminders.forEach { r ->
            val updatedTrigger = DateUtils.triggerMillisForDayAndTime(
                r.reminderEpochDay,
                prefs.reminderHour,
                prefs.reminderMinute
            )
            val refreshed = if (updatedTrigger != r.scheduledTriggerMillis) {
                r.copy(
                    scheduledTriggerMillis = updatedTrigger,
                    updatedAtMillis = System.currentTimeMillis()
                ).also { reminderDao.upsertReminder(it) }
            } else {
                r
            }
            scheduleReminder(appContext, refreshed)
        }
    }
}

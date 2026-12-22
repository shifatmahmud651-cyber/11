package com.example

import com.example.data.BillRecordEntity
import com.example.data.BillReminderEntity
import com.example.data.DateUtils
import com.example.notifications.ReminderWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderRuleTest {

    @Test
    fun dec22CollectionRemindsOnJan21() {
        val collectedDec22 = DateUtils.ymdToEpochDay(2026, 12, 22)
        val expectedNextJan22 = DateUtils.ymdToEpochDay(2027, 1, 22)
        val expectedReminderJan21 = DateUtils.ymdToEpochDay(2027, 1, 21)

        assertEquals(expectedNextJan22, DateUtils.nextCollectionEpochDay(collectedDec22))
        assertEquals(expectedReminderJan21, DateUtils.reminderEpochDay(collectedDec22))
    }

    @Test
    fun monthEndClampingWorksForFebAndLeapYear() {
        val jan31NonLeap = DateUtils.ymdToEpochDay(2027, 1, 31)
        assertEquals(DateUtils.ymdToEpochDay(2027, 2, 28), DateUtils.nextCollectionEpochDay(jan31NonLeap))
        assertEquals(DateUtils.ymdToEpochDay(2027, 2, 27), DateUtils.reminderEpochDay(jan31NonLeap))

        val jan31Leap = DateUtils.ymdToEpochDay(2028, 1, 31)
        assertEquals(DateUtils.ymdToEpochDay(2028, 2, 29), DateUtils.nextCollectionEpochDay(jan31Leap))
        assertEquals(DateUtils.ymdToEpochDay(2028, 2, 28), DateUtils.reminderEpochDay(jan31Leap))
    }

    @Test
    fun shouldNotifyOnlyWhenDueOverdueOrUnpaid() {
        val dec22 = DateUtils.ymdToEpochDay(2026, 12, 22)
        val jan20 = DateUtils.ymdToEpochDay(2027, 1, 20)
        val jan21 = DateUtils.ymdToEpochDay(2027, 1, 21)
        val jan22 = DateUtils.ymdToEpochDay(2027, 1, 22)
        val jan26 = DateUtils.ymdToEpochDay(2027, 1, 26)

        val reminder = BillReminderEntity(
            customerId = "DI-001",
            customerName = "Karim",
            address = "চিন্নি পুকুর",
            previousAmountMinor = 50000L,
            lastCollectionEpochDay = dec22,
            nextCollectionEpochDay = jan22,
            reminderEpochDay = jan21,
            scheduledTriggerMillis = 0L,
            isActive = true
        )
        val dec22PaidBill = BillRecordEntity(
            id = 1L,
            customerId = "DI-001",
            customerName = "Karim",
            address = "চিন্নি পুকুর",
            amountMinor = 50000L,
            previousPaymentPaid = true,
            collectionDateEpochDay = dec22,
            yearMonth = "2026-12",
            year = 2026
        )

        // Not due yet on Jan 20
        assertFalse(ReminderWorker.shouldNotifyCustomer(reminder, dec22PaidBill, jan20))
        // Due on Jan 21 (1 day before Jan 22)
        assertTrue(ReminderWorker.shouldNotifyCustomer(reminder, dec22PaidBill, jan21))
        // Still due on Jan 22 and overdue on Jan 26
        assertTrue(ReminderWorker.shouldNotifyCustomer(reminder, dec22PaidBill, jan22))
        assertTrue(ReminderWorker.shouldNotifyCustomer(reminder, dec22PaidBill, jan26))

        // Stops notifying once a newer paid bill is recorded
        val newerPaidBill = dec22PaidBill.copy(id = 2L, collectionDateEpochDay = jan20, yearMonth = "2027-01", year = 2027)
        assertFalse(ReminderWorker.shouldNotifyCustomer(reminder, newerPaidBill, jan21))

        // Unpaid bill from previous day triggers reminder even before next monthly cycle
        val unpaidBill = dec22PaidBill.copy(previousPaymentPaid = false)
        assertTrue(ReminderWorker.shouldNotifyCustomer(reminder, unpaidBill, dec22 + 1L))
    }

    @Test
    fun perCustomerNotificationIdsAreDistinctAndPositive() {
        val id1 = ReminderWorker.notificationIdForCustomer("DI-001")
        val id2 = ReminderWorker.notificationIdForCustomer("DI-002")
        assertTrue(id1 > 0)
        assertTrue(id2 > 0)
        assertTrue(id1 != id2)
        assertTrue(id1 != ReminderWorker.TEST_NOTIFICATION_ID)
    }
}

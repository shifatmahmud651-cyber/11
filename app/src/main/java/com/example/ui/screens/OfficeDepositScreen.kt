package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.BillPaymentEntity
import com.example.ui.components.BillSearchBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatusBadge
import com.example.ui.components.rememberDatePickerLauncher
import com.example.ui.viewmodel.BillCollectUiState
import com.example.util.DateMoneyUtils

@Composable
fun OfficeDepositScreen(
    uiState: BillCollectUiState,
    onUpdateDeposit: (paymentId: Long, deposited: Boolean, amount: Long, dateMillis: Long) -> Unit,
    onMarkAllPendingDeposited: () -> Unit
) {
    var filterMode by remember { mutableIntStateOf(0) } // 0 = All, 1 = Pending, 2 = Deposited
    var searchQuery by remember { mutableStateOf("") }
    var depositDialogTarget by remember { mutableStateOf<BillPaymentEntity?>(null) }
    var showBatchConfirmDialog by remember { mutableStateOf(false) }

    val m = uiState.metrics
    val pendingCount = uiState.payments.count { !it.isDepositedToOffice || it.depositedAmount < it.amount }
    val depositedCount = uiState.payments.count { it.isDepositedToOffice && it.depositedAmount >= it.amount }

    val filteredPayments = remember(uiState.payments, filterMode, searchQuery) {
        val q = searchQuery.trim().lowercase()
        uiState.payments.filter { pay ->
            val matchesSearch = q.isEmpty() ||
                pay.customerCode.lowercase().contains(q) ||
                pay.customerName.lowercase().contains(q) ||
                pay.address.lowercase().contains(q)
            val isFullyDeposited = pay.isDepositedToOffice && pay.depositedAmount >= pay.amount
            val matchesFilter = when (filterMode) {
                1 -> !isFullyDeposited
                2 -> isFullyDeposited
                else -> true
            }
            matchesSearch && matchesFilter
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "অফিসে টাকা জমা",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "অফিসে জমা দেওয়া হলে টিক মার্ক (✓) দিন",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (pendingCount > 0) {
                        Button(
                            onClick = { showBatchConfirmDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("mark_all_deposited_button")
                        ) {
                            Icon(Icons.Outlined.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("সব জমা ✓", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                // Summary Card
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("মোট আদায়", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                            Text(DateMoneyUtils.formatBdt(m.totalCollected), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("জমা সম্পন্ন", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(DateMoneyUtils.formatBdt(m.totalDepositedToOffice), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("জমা বাকি", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                            Text(DateMoneyUtils.formatBdt(m.remainingToDeposit), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                }

                BillSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "আইডি বা নাম দিয়ে বিল খুঁজুন..."
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = filterMode == 0,
                        onClick = { filterMode = 0 },
                        label = { Text("সব (${uiState.payments.size})") },
                        modifier = Modifier.testTag("office_filter_all")
                    )
                    FilterChip(
                        selected = filterMode == 1,
                        onClick = { filterMode = 1 },
                        label = { Text("জমা বাকি ($pendingCount)") },
                        modifier = Modifier.testTag("office_filter_pending")
                    )
                    FilterChip(
                        selected = filterMode == 2,
                        onClick = { filterMode = 2 },
                        label = { Text("জমা সম্পন্ন ($depositedCount)") },
                        modifier = Modifier.testTag("office_filter_done")
                    )
                }
            }

            if (filteredPayments.isEmpty()) {
                EmptyStateView(
                    icon = if (filterMode == 1) Icons.Outlined.CheckCircle else Icons.Outlined.AccountBalance,
                    title = if (filterMode == 1) "অফিসে জমা দেওয়ার কোনো বাকি নেই" else "কোনো বিল রেকর্ড পাওয়া যায়নি",
                    subtitle = if (filterMode == 1) "সবগুলো বিল অফিসে জমা দেওয়া হয়েছে।" else "মাসিক বিল কালেক্ট করলে এখানে টিক মার্ক দেওয়ার জন্য দেখাবে।"
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredPayments, key = { it.id }) { pay ->
                        val isDeposited = pay.isDepositedToOffice
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(
                                1.2.dp,
                                if (isDeposited) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Instant one-tap tick mark for Office Deposit!
                                Checkbox(
                                    checked = isDeposited,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            onUpdateDeposit(pay.id, true, pay.amount, System.currentTimeMillis())
                                        } else {
                                            onUpdateDeposit(pay.id, false, 0L, System.currentTimeMillis())
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.testTag("office_tick_${pay.id}")
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StatusBadge(
                                            text = pay.customerCode,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        StatusBadge(
                                            text = if (isDeposited) "জমা হয়েছে ✓" else "জমা বাকি",
                                            containerColor = if (isDeposited) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = if (isDeposited) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = pay.customerName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = "${pay.address} • আদায়: ${DateMoneyUtils.formatBanglaDate(pay.collectedAtMillis)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (isDeposited && pay.depositedDateMillis != null) {
                                        Text(
                                            text = "অফিসে জমা: ${DateMoneyUtils.formatBdt(pay.depositedAmount)} (${DateMoneyUtils.formatBanglaDate(pay.depositedDateMillis)})",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = DateMoneyUtils.formatBdt(pay.amount),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (isDeposited) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    TextButton(
                                        onClick = { depositDialogTarget = pay },
                                        contentPadding = PaddingValues(horizontal = 6.dp)
                                    ) {
                                        Text(
                                            text = if (isDeposited) "আপডেট" else "আংশিক জমা",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    depositDialogTarget?.let { payment ->
        var amountText by remember(payment) {
            mutableStateOf(
                if (payment.depositedAmount > 0L) payment.depositedAmount.toString()
                else payment.amount.toString()
            )
        }
        var dateMillis by remember(payment) {
            mutableLongStateOf(payment.depositedDateMillis ?: System.currentTimeMillis())
        }
        val openDatePicker = rememberDatePickerLauncher { dateMillis = it }

        AlertDialog(
            onDismissRequest = { depositDialogTarget = null },
            title = { Text("অফিস জমার তথ্য") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${payment.customerCode} (${payment.customerName})\nমোট বিল: ${DateMoneyUtils.formatBdt(payment.amount)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("জমা দেওয়ার পরিমাণ") },
                        prefix = { Text("৳ ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedCard(
                        onClick = { openDatePicker(dateMillis) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("জমার তারিখ: ${DateMoneyUtils.formatBanglaDate(dateMillis)}")
                            Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = amountText.toLongOrNull() ?: payment.amount
                        onUpdateDeposit(payment.id, true, amt.coerceIn(1L, payment.amount), dateMillis)
                        depositDialogTarget = null
                    }
                ) { Text("সংরক্ষণ করুন") }
            },
            dismissButton = {
                TextButton(onClick = { depositDialogTarget = null }) { Text("বাতিল") }
            }
        )
    }

    if (showBatchConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showBatchConfirmDialog = false },
            title = { Text("সব বাকি বিল অফিসে জমা দেবেন?") },
            text = {
                Text("মোট $pendingCount টি বাকি বিল (${DateMoneyUtils.formatBdt(m.remainingToDeposit)}) আজকের তারিখে অফিসে জমা সম্পন্ন (✓) হিসেবে মার্ক করতে চান?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onMarkAllPendingDeposited()
                        showBatchConfirmDialog = false
                    },
                    modifier = Modifier.testTag("confirm_batch_deposit_button")
                ) {
                    Text("হ্যাঁ, সব জমা ✓")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchConfirmDialog = false }) {
                    Text("বাতিল")
                }
            }
        )
    }
}

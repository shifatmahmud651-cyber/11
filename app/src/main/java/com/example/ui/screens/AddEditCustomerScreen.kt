package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.example.data.local.AppConstants
import com.example.data.local.BillPaymentEntity
import com.example.data.local.CustomerEntity
import com.example.ui.components.rememberDatePickerLauncher
import com.example.util.DateMoneyUtils

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditCustomerScreen(
    existingCustomer: CustomerEntity?,
    allCustomers: List<CustomerEntity>,
    allPayments: List<BillPaymentEntity>,
    onSaveNew: (
        codeSuffix: String,
        name: String,
        address: String,
        monthlyBill: Long,
        previousPaid: Boolean,
        nextDueDateMillis: Long,
        collectImmediately: Boolean,
        collectedAtMillis: Long,
        depositedToOffice: Boolean,
        onDone: (Boolean, String?) -> Unit
    ) -> Unit,
    onCollectExistingBill: (
        customerId: Long,
        name: String,
        address: String,
        monthlyBill: Long,
        collectedAtMillis: Long,
        depositedToOffice: Boolean,
        onDone: (Boolean, String?) -> Unit
    ) -> Unit,
    onSaveEdit: (
        customerId: Long,
        name: String,
        address: String,
        monthlyBill: Long,
        previousPaid: Boolean,
        nextDueDateMillis: Long,
        onDone: (Boolean, String?) -> Unit
    ) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val isEdit = existingCustomer != null

    var codeSuffix by remember(existingCustomer) {
        mutableStateOf(
            if (existingCustomer != null) DateMoneyUtils.extractCodeSuffix(existingCustomer.customerCode)
            else ""
        )
    }
    var name by remember(existingCustomer) { mutableStateOf(existingCustomer?.name ?: "") }
    var address by remember(existingCustomer) {
        mutableStateOf(existingCustomer?.address ?: AppConstants.ADDRESS_LIST.first())
    }
    var addressExpanded by remember { mutableStateOf(false) }

    val initialBill = existingCustomer?.monthlyBill ?: 500L
    var isCustomAmount by remember(existingCustomer) {
        mutableStateOf(initialBill !in AppConstants.PRESET_BILLS)
    }
    var selectedPresetBill by remember(existingCustomer) {
        mutableLongStateOf(if (initialBill in AppConstants.PRESET_BILLS) initialBill else 500L)
    }
    var customAmountText by remember(existingCustomer) {
        mutableStateOf(if (initialBill !in AppConstants.PRESET_BILLS) initialBill.toString() else "")
    }

    var previousPaid by remember(existingCustomer) { mutableStateOf(existingCustomer?.previousPaid ?: false) }
    var collectImmediately by remember(existingCustomer) { mutableStateOf(!isEdit) }
    var collectedAtMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var nextDueDateMillis by remember(existingCustomer) {
        mutableLongStateOf(
            existingCustomer?.nextDueDateMillis ?: DateMoneyUtils.startOfDayMillis()
        )
    }
    var lastAutoFilledKey by remember { mutableStateOf<String?>(null) }
    var showDuplicateMonthDialog by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    fun compactCodeKey(raw: String): String {
        return raw.trim()
            .replace(Regex("(?i)^di\\s*"), "")
            .replace(Regex("\\s+"), "")
            .lowercase()
    }

    val normalizedPreviewCode = remember(codeSuffix) { DateMoneyUtils.normalizeCustomerCode(codeSuffix) }
    val typedKey = remember(codeSuffix) { compactCodeKey(codeSuffix) }

    // Match existing customer for instant auto-fill (case & space insensitive: 101 / DI101 / DI 101)
    val matchedCustomer = remember(typedKey, allCustomers, isEdit) {
        if (isEdit || typedKey.isBlank()) null
        else allCustomers.find { compactCodeKey(it.customerCode) == typedKey }
    }

    // Fallback to latest bill record if customer exists only in past payment records
    val matchedFromPayment = remember(typedKey, matchedCustomer, allPayments, isEdit) {
        if (isEdit || matchedCustomer != null || typedKey.isBlank()) null
        else allPayments.firstOrNull { compactCodeKey(it.customerCode) == typedKey }
    }

    fun applyAutoFill(rawSuffix: String) {
        val key = compactCodeKey(rawSuffix)
        val foundCustomer = if (key.isBlank()) null else allCustomers.find { compactCodeKey(it.customerCode) == key }
        val foundPayment = if (foundCustomer != null || key.isBlank()) null else allPayments.firstOrNull { compactCodeKey(it.customerCode) == key }

        when {
            foundCustomer != null -> {
                name = foundCustomer.name
                address = foundCustomer.address
                if (foundCustomer.monthlyBill in AppConstants.PRESET_BILLS) {
                    isCustomAmount = false
                    selectedPresetBill = foundCustomer.monthlyBill
                    customAmountText = ""
                } else {
                    isCustomAmount = true
                    customAmountText = foundCustomer.monthlyBill.toString()
                }
                previousPaid = true
                collectImmediately = true
                lastAutoFilledKey = key
            }
            foundPayment != null -> {
                name = foundPayment.customerName
                address = foundPayment.address
                if (foundPayment.amount in AppConstants.PRESET_BILLS) {
                    isCustomAmount = false
                    selectedPresetBill = foundPayment.amount
                    customAmountText = ""
                } else {
                    isCustomAmount = true
                    customAmountText = foundPayment.amount.toString()
                }
                previousPaid = true
                collectImmediately = true
                lastAutoFilledKey = key
            }
            lastAutoFilledKey != null -> {
                // User changed ID away from a matched record -> reset auto-filled fields cleanly
                name = ""
                address = AppConstants.ADDRESS_LIST.first()
                isCustomAmount = false
                selectedPresetBill = 500L
                customAmountText = ""
                previousPaid = false
                lastAutoFilledKey = null
            }
        }
    }

    // Keep state in sync if data loads while screen is open
    LaunchedEffect(matchedCustomer?.id, matchedFromPayment?.id) {
        if (!isEdit && (matchedCustomer != null || matchedFromPayment != null) && lastAutoFilledKey != typedKey) {
            applyAutoFill(codeSuffix)
        }
    }

    // Check if the matched customer already has a bill recorded in the selected month
    val selectedMonthKey = remember(collectedAtMillis) { DateMoneyUtils.monthKey(collectedAtMillis) }
    val existingPaymentThisMonth = remember(matchedCustomer?.customerCode, selectedMonthKey, allPayments) {
        if (matchedCustomer == null) null
        else allPayments.find {
            it.customerCode.equals(matchedCustomer.customerCode, ignoreCase = true) &&
                it.billingMonthKey == selectedMonthKey
        }
    }

    // Quick suggestion chips from existing customers so collector can tap in 1 click
    val suggestedCustomers = remember(codeSuffix, allCustomers, isEdit) {
        if (isEdit) emptyList()
        else {
            val q = codeSuffix.trim().lowercase()
            val list = if (q.isEmpty()) {
                allCustomers.sortedByDescending { it.updatedAtMillis }
            } else {
                allCustomers.filter {
                    DateMoneyUtils.extractCodeSuffix(it.customerCode).lowercase().contains(q) ||
                        it.name.lowercase().contains(q)
                }
            }
            list.take(6)
        }
    }

    val openDueDatePicker = rememberDatePickerLauncher { picked ->
        nextDueDateMillis = DateMoneyUtils.startOfDayMillis(picked)
    }
    val openCollectDatePicker = rememberDatePickerLauncher { picked ->
        collectedAtMillis = picked
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when {
                            isEdit -> "গ্রাহকের তথ্য সম্পাদনা"
                            matchedCustomer != null -> "মাসিক বিল সংগ্রহ (${matchedCustomer.customerCode})"
                            else -> "নতুন বিল / গ্রাহক যোগ করুন"
                        },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("add_edit_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "ফিরে যান"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (isEdit) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "যে কোনো পরিবর্তন স্বয়ংক্রিয়ভাবে History তে তারিখ ও সময়সহ সংরক্ষিত থাকবে।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // 1. Customer ID with automatic DI prefix & instant auto-fill suggestions
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "১. গ্রাহক আইডি (স্বয়ংক্রিয় DI প্রিফিক্স)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = codeSuffix,
                        onValueChange = { input ->
                            if (!isEdit) {
                                val cleaned = input.replace(Regex("(?i)^di\\s*"), "").trimStart()
                                codeSuffix = cleaned
                                applyAutoFill(cleaned)
                                errorMessage = null
                            }
                        },
                        enabled = !isEdit,
                        prefix = {
                            Text(
                                text = "DI ",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        },
                        placeholder = { Text("101") },
                        supportingText = {
                            when {
                                matchedCustomer != null || matchedFromPayment != null -> Text(
                                    "আগের গ্রাহক পাওয়া গেছে! নাম, ঠিকানা ও বিল অটো-ফিল হয়েছে।",
                                    color = MaterialTheme.colorScheme.primary
                                )
                                normalizedPreviewCode.isNotBlank() -> Text(
                                    "নতুন গ্রাহক আইডি হবে: $normalizedPreviewCode",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                else -> Text("পুরোনো আইডি (যেমন: 101) লিখলে নাম, ঠিকানা ও বিল অটোমেটিক চলে আসবে")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_code_input"),
                        shape = RoundedCornerShape(14.dp)
                    )

                    if (!isEdit && suggestedCustomers.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "আগের গ্রাহক দ্রুত নির্বাচন:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            suggestedCustomers.forEach { c ->
                                AssistChip(
                                    onClick = {
                                        val suffix = DateMoneyUtils.extractCodeSuffix(c.customerCode)
                                        codeSuffix = suffix
                                        applyAutoFill(suffix)
                                        errorMessage = null
                                    },
                                    label = { Text("${c.customerCode} • ${c.name}", maxLines = 1) },
                                    modifier = Modifier.testTag("suggest_customer_${c.id}")
                                )
                            }
                        }
                    }
                }
            }

            // Auto-filled Info Banner
            AnimatedVisibility(visible = matchedCustomer != null) {
                matchedCustomer?.let { c ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "আগের বিল থেকে তথ্য অটোমেটিক চলে এসেছে (${c.customerCode})",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                val lastPaidText = c.lastCollectedDateMillis?.let {
                                    "সর্বশেষ বিল: ${DateMoneyUtils.formatBanglaDate(it)}"
                                } ?: "সর্বশেষ বিল: এখনো আদায় হয়নি"
                                Text(
                                    text = "${c.name} • ${c.address} • ${DateMoneyUtils.formatBdt(c.monthlyBill)}\n$lastPaidText",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // Prominent Warning Banner when adding a SECOND bill in the SAME MONTH!
            AnimatedVisibility(visible = existingPaymentThisMonth != null) {
                existingPaymentThisMonth?.let { dup ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("duplicate_month_warning_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = "সতর্কতা",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "সতর্কতা: একই মাসে দুইবার বিল!",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = "${dup.customerCode} গ্রাহকের ${DateMoneyUtils.formatBanglaDate(dup.collectedAtMillis)} তারিখে ইতিমধ্যে ${DateMoneyUtils.formatBdt(dup.amount)} বিল যোগ করা হয়েছে। অন্য মাসের বিল হলে নিচে তারিখ পরিবর্তন করুন।",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // 2. Customer Name & 3. Address Dropdown
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "২. গ্রাহকের নাম ও ৩. ঠিকানা",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            errorMessage = null
                        },
                        label = { Text("গ্রাহকের সম্পূর্ণ নাম") },
                        placeholder = { Text("যেমন: রহিম উদ্দিন") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_name_input"),
                        shape = RoundedCornerShape(14.dp)
                    )

                    ExposedDropdownMenuBox(
                        expanded = addressExpanded,
                        onExpandedChange = { addressExpanded = !addressExpanded }
                    ) {
                        OutlinedTextField(
                            value = address,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("ঠিকানা নির্বাচন করুন") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = addressExpanded)
                            },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                                .testTag("customer_address_dropdown"),
                            shape = RoundedCornerShape(14.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = addressExpanded,
                            onDismissRequest = { addressExpanded = false }
                        ) {
                            AppConstants.ADDRESS_LIST.forEachIndexed { idx, area ->
                                DropdownMenuItem(
                                    text = { Text("${idx + 1}. $area") },
                                    onClick = {
                                        address = area
                                        addressExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 4. Monthly Bill Amount
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "৪. মাসিক বিলের মূল্য (৳ BDT)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppConstants.PRESET_BILLS.forEach { amount ->
                            val selected = !isCustomAmount && selectedPresetBill == amount
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    isCustomAmount = false
                                    selectedPresetBill = amount
                                    errorMessage = null
                                },
                                label = { Text("৳ $amount") },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                        FilterChip(
                            selected = isCustomAmount,
                            onClick = {
                                isCustomAmount = true
                                errorMessage = null
                            },
                            label = { Text("Custom Amount") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier.testTag("custom_amount_chip")
                        )
                    }
                    if (isCustomAmount) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = customAmountText,
                            onValueChange = {
                                customAmountText = it.filter { ch -> ch.isDigit() }
                                errorMessage = null
                            },
                            label = { Text("নিজের ইচ্ছামতো বিলের পরিমাণ") },
                            prefix = { Text("৳ ") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_amount_input"),
                            shape = RoundedCornerShape(14.dp)
                        )
                    }
                }
            }

            // 5. Billing Date, Office Deposit Tick & Previous Payment
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isEdit && matchedCustomer == null) {
                        Text(
                            text = "৫. পূর্ববর্তী পেমেন্ট (আগে বিল পরিশোধ হয়েছে কি না?)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { previousPaid = true },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = previousPaid,
                                    onCheckedChange = { previousPaid = it },
                                    modifier = Modifier.testTag("prev_paid_yes")
                                )
                                Text("হ্যাঁ (পরিশোধিত)")
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { previousPaid = false },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = !previousPaid,
                                    onCheckedChange = { previousPaid = !it },
                                    modifier = Modifier.testTag("prev_paid_no")
                                )
                                Text("না (বকেয়া)")
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { collectImmediately = !collectImmediately },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = collectImmediately,
                                onCheckedChange = { collectImmediately = it },
                                modifier = Modifier.testTag("collect_immediately_checkbox")
                            )
                            Column {
                                Text(
                                    text = "এখনই এই মাসের বিল আদায় হিসেবে যুক্ত করুন",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                                )
                                Text(
                                    text = "পরবর্তী রিমাইন্ডার: ${DateMoneyUtils.formatBanglaDate(DateMoneyUtils.computeNextDueDateMillis(collectedAtMillis))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (!isEdit && (matchedCustomer != null || collectImmediately)) {
                        OutlinedCard(
                            onClick = { openCollectDatePicker(collectedAtMillis) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pick_collect_date_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.CalendarToday,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "বিল আদায়ের তারিখ (পরবর্তী রিমাইন্ডার অটো সেট হবে)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = DateMoneyUtils.formatBanglaDate(collectedAtMillis),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Text(
                                            text = "পরবর্তী: ${DateMoneyUtils.formatBanglaDate(DateMoneyUtils.computeNextDueDateMillis(collectedAtMillis))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Text(
                                    text = "পরিবর্তন",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (isEdit) {
                        Text(
                            text = "৫. পূর্ববর্তী পেমেন্ট ও পরবর্তী তারিখ",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { previousPaid = true },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = previousPaid, onCheckedChange = { previousPaid = it })
                                Text("হ্যাঁ (পরিশোধিত)")
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { previousPaid = false },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = !previousPaid, onCheckedChange = { previousPaid = !it })
                                Text("না (বকেয়া)")
                            }
                        }
                    }

                    if (isEdit || (!collectImmediately && matchedCustomer == null)) {
                        OutlinedCard(
                            onClick = { openDueDatePicker(nextDueDateMillis) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pick_due_date_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.CalendarToday,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "পরবর্তী বিল আদায়ের তারিখ",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = DateMoneyUtils.formatBanglaDate(nextDueDateMillis),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                    }
                                }
                                Text(
                                    text = "পরিবর্তন",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            errorMessage?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                onClick = {
                    val amount = if (isCustomAmount) customAmountText.toLongOrNull() ?: 0L else selectedPresetBill
                    if (!isEdit && codeSuffix.trim().isEmpty()) {
                        errorMessage = "গ্রাহক আইডি (DI এর পরের অংশ) লিখুন।"
                        return@Button
                    }
                    if (name.trim().isEmpty()) {
                        errorMessage = "গ্রাহকের নাম লিখুন।"
                        return@Button
                    }
                    if (amount <= 0L) {
                        errorMessage = "সঠিক বিলের পরিমাণ লিখুন।"
                        return@Button
                    }

                    // Warn if adding a SECOND bill in the same month!
                    if (!isEdit && matchedCustomer != null && existingPaymentThisMonth != null) {
                        showDuplicateMonthDialog = true
                        return@Button
                    }

                    isSaving = true
                    when {
                        isEdit && existingCustomer != null -> {
                            onSaveEdit(
                                existingCustomer.id,
                                name,
                                address,
                                amount,
                                previousPaid,
                                nextDueDateMillis
                            ) { ok, err ->
                                isSaving = false
                                if (ok) onBack() else errorMessage = err
                            }
                        }
                        matchedCustomer != null -> {
                            onCollectExistingBill(
                                matchedCustomer.id,
                                name,
                                address,
                                amount,
                                collectedAtMillis,
                                false
                            ) { ok, err ->
                                isSaving = false
                                if (ok) onBack() else errorMessage = err
                            }
                        }
                        else -> {
                            onSaveNew(
                                codeSuffix,
                                name,
                                address,
                                amount,
                                previousPaid,
                                nextDueDateMillis,
                                collectImmediately,
                                collectedAtMillis,
                                false
                            ) { ok, err ->
                                isSaving = false
                                if (ok) onBack() else errorMessage = err
                            }
                        }
                    }
                },
                enabled = !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("save_customer_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (!isEdit && existingPaymentThisMonth != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        isEdit -> "পরিবর্তন সংরক্ষণ করুন"
                        matchedCustomer != null && existingPaymentThisMonth != null -> "এই মাসে ইতিমধ্যে বিল যোগ হয়েছে!"
                        matchedCustomer != null -> "মাসিক বিল আদায় করুন"
                        else -> "Save করুন"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showDuplicateMonthDialog && existingPaymentThisMonth != null) {
        val dup = existingPaymentThisMonth
        AlertDialog(
            onDismissRequest = { showDuplicateMonthDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = { Text("সতর্কতা: একই মাসে দুইবার বিল!") },
            text = {
                Text(
                    "${dup.customerCode} (${dup.customerName}) গ্রাহকের এই মাসে ইতিমধ্যে ${DateMoneyUtils.formatBanglaDate(dup.collectedAtMillis)} তারিখে ${DateMoneyUtils.formatBdt(dup.amount)} বিল যোগ করা হয়েছে।\n\nএকই মাসে দুইবার বিল যোগ করা বন্ধ রাখা হয়েছে। যদি অন্য মাসের বিল যোগ করতে চান, তাহলে বিল আদায়ের তারিখ পরিবর্তন করুন।"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDuplicateMonthDialog = false
                        openCollectDatePicker(collectedAtMillis)
                    }
                ) {
                    Text("তারিখ পরিবর্তন করুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDuplicateMonthDialog = false }) {
                    Text("ঠিক আছে")
                }
            }
        )
    }
}

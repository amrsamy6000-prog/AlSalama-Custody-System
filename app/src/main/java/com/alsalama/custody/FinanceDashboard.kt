package com.alsalama.custody

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import java.util.Date
import kotlinx.coroutines.delay
import java.util.UUID

// Monthly category totals are sorted descending and rendered in a three-column grid.
private val FinanceGreen = Color(0xFF176B55)
private val FinanceDark = Color(0xFF153F35)
private val FinanceMuted = Color(0xFF718079)
private val FinancePeople = listOf("عمرو سامي", "عبدالله", "أحمد حسن", "أحمد حمدي", "محمد السيد", "أحمد ياسر")

private data class FinanceExpense(val id: String, val employeeName: String, val amount: Double, val date: Date?)
private data class CustodyMovement(
    val employeeName: String,
    val type: String,
    val amount: Double,
    val expenseId: String?,
    val settlementDirection: String? = null,
    val date: Date? = null,
    val settlementFinal: Boolean = false
)
private data class FinanceCustodyPeriod(val employeeName: String, val closedAt: Date?)

private fun financeEmployeeAliases(name: String): List<String> = when (name) {
    "عمرو سامي" -> listOf("عمرو سامي", "عمرو")
    else -> listOf(name)
}

private fun financeMoney(value: Double): String {
    val symbols = DecimalFormatSymbols(Locale.US)
    return DecimalFormat("#,##0.##", symbols).format(BigDecimal.valueOf(value))
}

@Composable
internal fun FinanceDashboardScreen(
    onOpenPerson: (String) -> Unit,
    onOpenFinancialActions: () -> Unit,
    onOpenWorkerAdvances: () -> Unit = {},
    showManagerTools: Boolean = false,
    onOpenStatistics: () -> Unit = {},
    onOpenReview: () -> Unit = {},
    onSignOut: () -> Unit,
    headerName: String = "سامي",
) {
    var expenses by remember { mutableStateOf<List<FinanceExpense>>(emptyList()) }
    var movements by remember { mutableStateOf<List<CustodyMovement>>(emptyList()) }
    var custodyPeriods by remember { mutableStateOf<List<FinanceCustodyPeriod>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var expensesLoaded by remember { mutableStateOf(false) }
    var movementsLoaded by remember { mutableStateOf(false) }
    var periodsLoaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val readPrefs = remember(context) { context.getSharedPreferences("alsalama_finance_unread", android.content.Context.MODE_PRIVATE) }
    var readWatermarks by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }

    LaunchedEffect(readPrefs) {
        val now = System.currentTimeMillis()
        val initial = FinancePeople.associateWith { person ->
            val key = "last_read_${person}"
            if (readPrefs.contains(key)) readPrefs.getLong(key, now)
            else now.also { readPrefs.edit().putLong(key, it).apply() }
        }
        readWatermarks = initial
    }

    DisposableEffect(Unit) {
        val db = FirebaseFirestore.getInstance()
        val expenseListener: ListenerRegistration = db.collection("expenses")
            .addSnapshotListener { snapshot, expenseError ->
                if (expenseError != null) {
                    error = expenseError.localizedMessage ?: "تعذر تحميل المصروفات"
                    expensesLoaded = true
                    loading = !(expensesLoaded && movementsLoaded && periodsLoaded)
                } else if (snapshot != null) {
                    expenses = snapshot.documents
                        .filter {
                            it.getString("status") == "active" &&
                                !isWorkerAdvanceExpense(it.getString("expenseType"), it.getString("category"), it.getString("description"))
                        }
                        .map {
                            FinanceExpense(
                                it.id,
                                it.getString("employeeName").orEmpty(),
                                (it.get("amount") as? Number)?.toDouble() ?: 0.0,
                                it.getTimestamp("createdAt")?.toDate()
                                    ?: it.getTimestamp("createdAtLocal")?.toDate()
                                    ?: (it.get("createdAtLocal") as? Date)
                            )
                        }
                    expensesLoaded = true
                    loading = !(expensesLoaded && movementsLoaded && periodsLoaded)
                    error = null
                }
            }
        val movementListener: ListenerRegistration = db.collection("custody_transactions")
            .addSnapshotListener { snapshot, movementError ->
                if (movementError != null) {
                    error = movementError.localizedMessage ?: "تعذر تحميل حركات العهد"
                    movementsLoaded = true
                    loading = !(expensesLoaded && movementsLoaded && periodsLoaded)
                } else if (snapshot != null) {
                    movements = snapshot.documents.filter { it.getString("status") == "active" }.map {
                        CustodyMovement(
                            it.getString("employeeName").orEmpty(),
                            it.getString("type").orEmpty(),
                            (it.get("amount") as? Number)?.toDouble() ?: 0.0,
                            it.getString("expenseId"),
                            it.getString("settlementDirection"),
                            it.getTimestamp("createdAt")?.toDate()
                                ?: it.getTimestamp("createdAtLocal")?.toDate()
                                ?: (it.get("createdAtLocal") as? Date),
                            it.getBoolean("settlementFinal") == true
                        )
                    }
                    movementsLoaded = true
                    loading = !(expensesLoaded && movementsLoaded && periodsLoaded)
                    error = null
                }
            }
        val periodsListener: ListenerRegistration = db.collection("custody_periods")
            .addSnapshotListener { snapshot, periodError ->
                if (periodError != null) {
                    error = periodError.localizedMessage ?: "تعذر تحميل تصفيات العهد"
                    periodsLoaded = true
                    loading = !(expensesLoaded && movementsLoaded && periodsLoaded)
                } else if (snapshot != null) {
                    custodyPeriods = snapshot.documents.map { document ->
                        FinanceCustodyPeriod(
                            document.getString("employeeName").orEmpty(),
                            document.getTimestamp("closedAtLocal")?.toDate()
                                ?: (document.get("closedAtLocal") as? Date)
                                ?: document.getTimestamp("closedAt")?.toDate()
                                ?: (document.get("closedAt") as? Date)
                        )
                    }
                    periodsLoaded = true
                    loading = !(expensesLoaded && movementsLoaded && periodsLoaded)
                    error = null
                }
            }
        onDispose {
            expenseListener.remove()
            movementListener.remove()
            periodsListener.remove()
        }
    }

    // Keep only transactions that happened after each employee's latest final settlement.
    // A settled employee therefore contributes zero until new custody activity is recorded.
    val lastClosedAtByEmployee = FinancePeople.associateWith { person ->
        val aliases = financeEmployeeAliases(person)
        custodyPeriods.asSequence()
            .filter { it.employeeName in aliases }
            .mapNotNull { it.closedAt?.time }
            .maxOrNull() ?: 0L
    }
    fun isUnsettled(employeeName: String, date: Date?): Boolean {
        if (date == null) return false
        val person = FinancePeople.firstOrNull { employeeName in financeEmployeeAliases(it) } ?: return false
        return date.time > (lastClosedAtByEmployee[person] ?: 0L)
    }

    val openMovements = movements.filter {
        !it.settlementFinal && isUnsettled(it.employeeName, it.date)
    }
    val openExpenses = expenses.filter { isUnsettled(it.employeeName, it.date) }
    val totalFunding = openMovements.filter { it.type == "funding" }.sumOf { it.amount }
    val totalReturns = openMovements.filter {
        it.type == "return" && it.settlementDirection != "factory_pays_employee"
    }.sumOf { it.amount }
    val totalReimbursements = openMovements.filter {
        it.type == "return" && it.settlementDirection == "factory_pays_employee"
    }.sumOf { it.amount }
    val linkedExpenseIds = openMovements.asSequence()
        .filter { it.type == "expense" }
        .mapNotNull { it.expenseId }
        .toSet()
    val ledgerExpenses = openMovements.filter { it.type == "expense" }.sumOf { it.amount }
    val legacyExpenses = openExpenses.filter { it.id !in linkedExpenseIds }.sumOf { it.amount }
    val totalExpenses = ledgerExpenses + legacyExpenses
    val remaining = totalFunding - totalExpenses - totalReturns + totalReimbursements

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF2F6F4)) {
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("أهلاً يا $headerName", color = FinanceDark, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                    Text("الإدارة المالية", color = FinanceMuted, fontSize = 12.sp)
                }
                TextButton(onClick = onSignOut) {
                    Text("تغيير الحساب", color = FinanceMuted, fontSize = 11.sp)
                }
            }

            Spacer(Modifier.height(8.dp))
            Card(
                Modifier.fillMaxWidth().clickable(onClick = onOpenFinancialActions),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = FinanceDark),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(Modifier.padding(horizontal = 9.dp, vertical = 7.dp)) {
                    Text("ملخص العهد غير المُصفّاة", color = Color(0xFFD7E9E0), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        FinanceMetric("العهد", totalFunding, Color.White, Modifier.weight(1f))
                        FinanceMetric("المصروفات", totalExpenses, Color(0xFFFFD5B7), Modifier.weight(1f))
                        FinanceMetric("المتبقي", remaining, if (remaining < -0.009) Color(0xFFFF5B5B) else Color(0xFFB7F0CB), Modifier.weight(1f))
                    }
                }
            }

            if (loading) {
                Spacer(Modifier.height(8.dp))
                Text("جارٍ تحديث البيانات...", color = FinanceMuted, fontSize = 11.sp)
            }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text("تعذر تحديث بعض البيانات: " + error, color = Color(0xFFB45309), fontSize = 11.sp)
            }

            if (showManagerTools) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Card(
                        Modifier.weight(1f).clickable(onClick = onOpenStatistics),
                        shape = RoundedCornerShape(13.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("📊", fontSize = 22.sp)
                            Text("الإحصائيات", color = FinanceDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                    Card(
                        Modifier.weight(1f).clickable(onClick = onOpenReview),
                        shape = RoundedCornerShape(13.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("📝", fontSize = 22.sp)
                            Text("مصروفات تحتاج مراجعة", color = FinanceDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
    
    
            }

            Spacer(Modifier.height(17.dp))
            Text("الموظفون", color = FinanceDark, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(9.dp))
            FinancePeople.forEach { person ->
                val aliases = financeEmployeeAliases(person)
                val unreadCount = expenses.count { expense ->
                    expense.employeeName in aliases &&
                        expense.date != null &&
                        expense.date.time > (readWatermarks[person] ?: Long.MAX_VALUE)
                }
                Card(
                    Modifier.fillMaxWidth().padding(bottom = 9.dp).clickable {
                        val latestVisibleExpense = expenses
                            .filter { it.employeeName in aliases }
                            .mapNotNull { it.date?.time }
                            .maxOrNull() ?: System.currentTimeMillis()
                        readPrefs.edit().putLong("last_read_${person}", latestVisibleExpense).apply()
                        readWatermarks = readWatermarks + (person to latestVisibleExpense)
                        onOpenPerson(person)
                    },
                    shape = RoundedCornerShape(15.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 17.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(person, modifier = Modifier.weight(1f), color = FinanceDark, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        if (unreadCount > 0) {
                            Box(
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .size(27.dp)
                                    .background(FinanceGreen, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (unreadCount > 99) "99+" else unreadCount.toString(),
                                    color = Color.White,
                                    fontSize = if (unreadCount > 99) 9.sp else 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        Text("‹", color = FinanceGreen, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Card(
                Modifier.fillMaxWidth().padding(bottom = 10.dp).clickable(onClick = onOpenWorkerAdvances),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE5F0EB)),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).background(Color(0xFFD0E4DA), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Text("س", color = Color(0xFF176B55), fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("سلف العمال", color = Color(0xFF153F35), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Text("كشف السلف ومتابعة المبالغ الشهرية", color = Color(0xFF547568), fontSize = 12.sp)
                    }
                    Text("‹", color = Color(0xFF176B55), fontSize = 27.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
internal fun FinancialActionsScreen(
    onFundCustody: () -> Unit,
    onOpenStatistics: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenAllExpenses: () -> Unit,
    onOpenWorkerAdvances: () -> Unit,
    onBack: () -> Unit,
    onSignOut: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF2F6F4)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("رجوع", color = FinanceGreen, fontWeight = FontWeight.Bold) }
                TextButton(onClick = onSignOut) { Text("تغيير الحساب", color = FinanceMuted) }
            }
            Spacer(Modifier.height(12.dp))
            Text("الإجراءات المالية", color = FinanceDark, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
            Text("إدارة تمويل العهد والإحصائيات", color = FinanceMuted, fontSize = 13.sp)
            Spacer(Modifier.height(22.dp))
            FinanceAction("＋", "تمويل عهدة", "تسجيل مبلغ جديد مع الموظف", onFundCustody)
            FinanceAction("📊", "الإحصائيات", "إجمالي المصروفات حسب التصنيف", onOpenStatistics)
            FinanceAction("▤", "السجل", "عرض وبحث في جميع المصروفات المسجلة", onOpenAllExpenses)
        }
    }
}

@Composable
private fun FinanceMetric(label: String, amount: Double, valueColor: Color, modifier: Modifier) {
    Column(
        modifier.background(Color(0x22FFFFFF), RoundedCornerShape(10.dp))
            .padding(horizontal = 5.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = Color(0xFFD7E9E0), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Text(financeMoney(amount), color = valueColor, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text("جنيه", color = Color(0xFFD7E9E0), fontSize = 9.sp)
    }
}

@Composable
private fun FinanceAction(icon: String, title: String, description: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(bottom = 9.dp).clickable(onClick = onClick), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(43.dp).background(Color(0xFFE6F1EC), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                Text(icon, color = FinanceGreen, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, color = FinanceDark, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(description, color = FinanceMuted, fontSize = 11.sp)
            }
            Text("‹", color = FinanceGreen, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun FundingEntryScreen(createdBy: String, onBack: () -> Unit) {
    val people = listOf("عمرو سامي", "عبدالله", "أحمد حسن", "أحمد حمدي", "محمد السيد", "أحمد ياسر")
    var selectedPerson by remember { mutableStateOf(people.first()) }
    var amount by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var showAmountDialog by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf(false) }
    var syncConfirmed by remember { mutableStateOf(false) }
    val amountValue = amount.trim().replace(',', '.').toDoubleOrNull()
    val amountFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(showAmountDialog) {
        if (showAmountDialog) {
            delay(250)
            amountFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF2F6F4)) {
        Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
            TextButton(onClick = onBack) { Text("رجوع", color = FinanceGreen, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(10.dp))
            Text("تمويل عهدة جديدة", color = FinanceDark, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
            Text("اختر الموظف ثم اضغط على بطاقة التمويل لإدخال المبلغ", color = FinanceMuted, fontSize = 14.sp)
            Spacer(Modifier.height(22.dp))
            Text("صاحب العهدة", color = FinanceDark, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(9.dp))
            people.forEach { person ->
                val selected = selectedPerson == person
                Card(
                    Modifier.fillMaxWidth().padding(bottom = 9.dp).clickable {
                        selectedPerson = person
                        amount = ""
                        message = null
                        success = false
                        syncConfirmed = false
                        showAmountDialog = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFFE2F1E8) else Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 2.dp else 1.dp)
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (selected) "●" else "○", color = FinanceGreen, fontSize = 20.sp)
                        Text(person, modifier = Modifier.weight(1f).padding(start = 10.dp), color = FinanceDark, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                        Text("تمويل", color = FinanceGreen, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("اضغط على اسم الموظف لفتح نافذة تسجيل مبلغ التمويل.", color = FinanceMuted, fontSize = 13.sp)
        }
    }

    if (showAmountDialog) {
        AlertDialog(
            onDismissRequest = { if (!saving) showAmountDialog = false },
            title = {
                if (!success) Text("تمويل عهدة - $selectedPerson", color = FinanceDark, fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (success) {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier.size(92.dp).background(Color(0xFFE0F3E7), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("✓", color = Color(0xFF16834A), fontSize = 58.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.height(16.dp))
                        Text("تمام", color = Color(0xFF16834A), fontSize = 38.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(7.dp))
                        Text(if (syncConfirmed) "تمت المزامنة بنجاح" else "اتحفظ على الموبايل، وهيتبعت أول ما النت يرجع", color = FinanceDark, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                        Text("تم تسجيل مبلغ ${financeMoney(amount.trim().replace(',', '.').toDoubleOrNull() ?: 0.0)} جنيه في عهدة $selectedPerson", color = FinanceMuted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    } else {
                        Text("اكتب المبلغ الذي تم تسليمه للموظف بالجنيه", color = FinanceMuted, fontSize = 13.sp)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = amount,
                            onValueChange = { input ->
                                val normalized = input.replace('٫', '.')
                                amount = normalized.filter { it.isDigit() || it == '.' || it == ',' }
                                    .let { cleaned ->
                                        val decimalIndex = cleaned.indexOfFirst { it == '.' || it == ',' }
                                        if (decimalIndex < 0) cleaned
                                        else cleaned.take(decimalIndex + 1) +
                                            cleaned.drop(decimalIndex + 1).filter { it != '.' && it != ',' }
                                    }
                                message = null
                            },
                            trailingIcon = {
                                TextButton(onClick = {
                                    if (!amount.contains('.') && !amount.contains(',')) amount += "."
                                }) {
                                    Text(".", color = FinanceGreen, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().focusRequester(amountFocusRequester),
                            singleLine = true,
                            label = { Text("مبلغ التمويل بالجنيه", fontSize = 14.sp) },
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontSize = 30.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = FinanceDark,
                                textAlign = TextAlign.Center
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(14.dp)
                        )
                        if (message != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(message.orEmpty(), color = Color(0xFFB45309), fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                if (success) {
                    TextButton(onClick = { showAmountDialog = false; amount = ""; message = null; success = false; syncConfirmed = false }) {
                        Text("تمام", color = FinanceGreen, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = {
                            val value = amountValue
                            if (value == null || value <= 0.0) {
                                message = "اكتب مبلغ صحيح أكبر من صفر."
                            } else {
                                saving = true
                                val movement = hashMapOf<String, Any>(
                                    "type" to "funding",
                                    "employeeName" to selectedPerson,
                                    "amount" to value,
                                    "currency" to "EGP",
                                    "createdBy" to createdBy,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "createdAtLocal" to Date(),
                                    "status" to "active"
                                )
                                val movementId = UUID.randomUUID().toString()
                                // Firestore writes are queued in its persistent local cache immediately.
                                // Show local acceptance now; send push only after the server confirms sync.
                                FirebaseFirestore.getInstance().collection("custody_transactions")
                                    .document(movementId).set(movement)
                                    .addOnSuccessListener {
                                        syncConfirmed = true
                                        SalamaPush.notifyEvent("funding", movementId)
                                    }
                                    .addOnFailureListener { error ->
                                        syncConfirmed = false
                                        message = "تعذر مزامنة التمويل مع السيرفر: " + (error.localizedMessage ?: "راجع الصلاحيات والاتصال")
                                    }
                                saving = false
                                success = true
                                message = "تم حفظ التمويل على الجهاز، وسيتم إرساله تلقائيًا عند عودة الإنترنت."
                                playSalamaSuccessSound()
                            }
                        },
                        enabled = !saving && amountValue != null && amountValue > 0.0,
                        colors = ButtonDefaults.buttonColors(containerColor = FinanceGreen),
                        modifier = Modifier.height(58.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("✓", fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                            Spacer(Modifier.size(9.dp))
                            Text(
                                if (saving) "جارٍ تأكيد التمويل..." else "تأكيد التمويل",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            },
            dismissButton = {
                if (!success) TextButton(onClick = { if (!saving) showAmountDialog = false }) {
                    Text("إلغاء", color = FinanceMuted)
                }
            },
            containerColor = Color.White
        )
    }
}

private data class ExpenseCategoryTotal(val name: String, val icon: String, val amount: Double)
private data class StatisticsExpenseRow(val id: String, val category: String, val amount: Double, val description: String, val employeeName: String, val date: Date?)
private data class StatisticsVehicle(val name: String, val icon: String)
private val StatisticsVehicles = listOf(StatisticsVehicle("الفيرنا", "🚙"), StatisticsVehicle("الجامبو", "🚚"), StatisticsVehicle("الشاهين", "🚘"))
private val DetailedStatisticsCategories = setOf("وقود", "مأكولات ومشروبات", "مواصلات وانتقالات", "صيانة سيارات", "كارتات ورسوم عبور")

private fun statisticsNormalize(value: String): String = value.trim().lowercase(Locale.ROOT)
    .replace("أ", "ا").replace("إ", "ا").replace("آ", "ا").replace("ى", "ي").replace("ة", "ه")
    .replace("ؤ", "و").replace("ئ", "ي").replace(Regex("[^\\p{L}\\p{N}]+"), " ")
    .trim().replace(Regex("\\s+"), " ")

private fun statisticsEmployeeKey(name: String): String {
    val value = statisticsNormalize(name)
    return when {
        value.contains("عمرو") -> "عمرو سامي"
        value.contains("عبدالله") -> "عبدالله"
        value.contains("احمد حسن") -> "أحمد حسن"
        else -> name.trim()
    }
}
private fun statisticsExplicitVehicle(description: String): String? {
    val value = statisticsNormalize(description)
    return when {
        value.contains("فيرنا") -> "الفيرنا"
        value.contains("شاهين") -> "الشاهين"
        value.contains("جامبو") -> "الجامبو"
        else -> null
    }
}
private fun statisticsDefaultVehicle(employee: String): String? = when (statisticsEmployeeKey(employee)) {
    "عمرو سامي" -> "الفيرنا"
    "عبدالله" -> "الشاهين"
    "أحمد حسن" -> "الجامبو"
    else -> null
}
private fun statisticsVehicleForExpense(category: String, row: StatisticsExpenseRow): String? {
    val value = statisticsNormalize(row.description)
    val employee = statisticsEmployeeKey(row.employeeName)
    return when (category) {
        "وقود" -> statisticsExplicitVehicle(row.description) ?: when {
            employee == "عمرو سامي" && value.contains("بنزين") -> "الفيرنا"
            employee == "عبدالله" && value.contains("بنزين") -> "الشاهين"
            employee == "أحمد حسن" && value.contains("بنزين") -> "الشاهين"
            employee == "أحمد حسن" && (value.contains("سولار") || value.contains("جاز")) -> "الجامبو"
            else -> null
        }
        "صيانة سيارات" -> statisticsExplicitVehicle(row.description) ?: statisticsDefaultVehicle(employee)
        "كارتات ورسوم عبور" -> if (value.contains("ميزان")) "الجامبو" else statisticsDefaultVehicle(employee)
        else -> null
    }
}

private val ApprovedExpenseCategories = listOf(
    "إكراميات",
    "مأكولات ومشروبات",
    "مواصلات وانتقالات",
    "وقود",
    "صيانة سيارات",
    "مستلزمات إنتاج",
    "خامات",
    "كارتات ورسوم عبور",
    "نقل وشحن",
    "أخرى"
)

private fun statisticsCategoryName(raw: String): String = when (raw.trim()) {
    "مستلزمات انتاج", "مستلزمات ورشة", "أدوات وسلامة ومستلزمات عامة" -> "مستلزمات إنتاج"
    "صيانة ومصنعية" -> "صيانة سيارات"
    "خامات وقطع غيار ومستلزمات تشغيل" -> "خامات"
    "كارتة ورسوم عبور", "كارتا ورسوم عبور", "كرتة ورسوم عبور" -> "كارتات ورسوم عبور"
    "إكراميات" -> "إكراميات"
    else -> raw.trim().takeIf { it in ApprovedExpenseCategories } ?: "أخرى"
}

private fun statisticsCategoryIcon(category: String): String = when (category) {
    "وقود" -> "⛽"
    "مأكولات ومشروبات" -> "🥪"
    "خامات" -> "🧱"
    "مستلزمات إنتاج" -> "⚙️"
    "مواصلات وانتقالات", "نقل وشحن" -> "🚚"
    "صيانة سيارات" -> "🚗"
    "كارتات ورسوم عبور" -> "🛣️"
    "إكراميات" -> "🤝"
    else -> "📌"
}

private fun statisticsMonthBounds(nowMillis: Long = System.currentTimeMillis()): Pair<Long, Long> {
    val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Cairo")).apply {
        timeInMillis = nowMillis
        set(java.util.Calendar.DAY_OF_MONTH, 1)
        set(java.util.Calendar.HOUR_OF_DAY, 0)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }
    val start = calendar.timeInMillis
    calendar.add(java.util.Calendar.MONTH, 1)
    return start to calendar.timeInMillis
}

private fun statisticsMonthLabel(nowMillis: Long): String =
    java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale("ar", "EG")).apply {
        timeZone = java.util.TimeZone.getTimeZone("Africa/Cairo")
    }.format(Date(nowMillis))

private fun statisticsMoney(value: Double): String =
    java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols(java.util.Locale.US)).format(value)

private fun statisticsMonthBounds(year: Int, month: Int): Pair<Long, Long> {
    val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Cairo")).apply {
        clear()
        set(java.util.Calendar.YEAR, year)
        set(java.util.Calendar.MONTH, month - 1)
        set(java.util.Calendar.DAY_OF_MONTH, 1)
    }
    val start = calendar.timeInMillis
    calendar.add(java.util.Calendar.MONTH, 1)
    return start to calendar.timeInMillis
}

private fun statisticsMonthLabel(year: Int, month: Int): String {
    val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Cairo")).apply {
        clear()
        set(java.util.Calendar.YEAR, year)
        set(java.util.Calendar.MONTH, month - 1)
        set(java.util.Calendar.DAY_OF_MONTH, 1)
    }
    return java.text.SimpleDateFormat("MMMM", java.util.Locale("ar", "EG")).apply {
        timeZone = java.util.TimeZone.getTimeZone("Africa/Cairo")
    }.format(calendar.time)
}

@Composable
internal fun ExpenseStatisticsScreen(onBack: () -> Unit, allowEditExpenseCategories: Boolean = false) {
    var expenseRows by remember { mutableStateOf<List<StatisticsExpenseRow>>(emptyList()) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val cairoCalendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Cairo"))
    var selectedYear by remember { mutableStateOf(cairoCalendar.get(java.util.Calendar.YEAR)) }
    var selectedMonth by remember { mutableStateOf(cairoCalendar.get(java.util.Calendar.MONTH) + 1) }
    var showMonthPicker by remember { mutableStateOf(false) }
    var yearInput by remember { mutableStateOf(selectedYear.toString()) }
    var editingOtherExpense by remember { mutableStateOf<StatisticsExpenseRow?>(null) }
    var selectedOtherCategory by remember { mutableStateOf("أخرى") }
    var otherCategoryMenuExpanded by remember { mutableStateOf(false) }
    var savingOtherCategory by remember { mutableStateOf(false) }
    var otherCategoryMessage by remember { mutableStateOf<String?>(null) }
    val editableExpenseCategories = listOf("إكراميات", "مأكولات ومشروبات", "مواصلات وانتقالات", "وقود", "صيانة سيارات", "مستلزمات إنتاج", "خامات", "كارتات ورسوم عبور", "نقل وشحن", "أخرى")

    // Keep the current month and year synchronized when the calendar rolls over.
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            val bounds = statisticsMonthBounds(
                java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Cairo")).apply { timeInMillis = now }.get(java.util.Calendar.YEAR),
                java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Cairo")).apply { timeInMillis = now }.get(java.util.Calendar.MONTH) + 1
            )
            val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Cairo")).apply { timeInMillis = now }
            val nextMonth = bounds.second
            delay((nextMonth - now).coerceAtLeast(1000L))
            val current = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Cairo"))
            selectedYear = current.get(java.util.Calendar.YEAR)
            selectedMonth = current.get(java.util.Calendar.MONTH) + 1
            yearInput = selectedYear.toString()
        }
    }

    DisposableEffect(Unit) {
        val expenseListener = FirebaseFirestore.getInstance().collection("expenses").addSnapshotListener { snapshot, e ->
            if (e != null) {
                error = e.localizedMessage ?: "تعذر تحميل المصروفات"
                loading = false
            } else if (snapshot != null) {
                expenseRows = snapshot.documents
                    .filter { it.getString("status") == "active" && !isWorkerAdvanceExpense(it.getString("expenseType"), it.getString("category"), it.getString("description")) }
                    .map { doc ->
                        val description = doc.getString("description").orEmpty()
                        val storedCategory = doc.getString("category").orEmpty()
                        val detectedCategory = classifyExpense(description).category
                        // The stored category must remain authoritative after a manager manually moves an expense.
                        val category = storedCategory.ifBlank { detectedCategory }
                        StatisticsExpenseRow(
                            id = doc.id,
                            category = category,
                            amount = (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                            description = description,
                            employeeName = doc.getString("employeeName").orEmpty(),
                            date = doc.getTimestamp("createdAt")?.toDate()
                                ?: doc.getTimestamp("createdAtLocal")?.toDate()
                                ?: (doc.get("createdAtLocal") as? Date)
                        )
                    }
                loading = false
                error = null
            }
        }
        onDispose { expenseListener.remove() }
    }

    val bounds = statisticsMonthBounds(selectedYear, selectedMonth)
    val monthRows = expenseRows.filter { row ->
        row.date?.time?.let { it >= bounds.first && it < bounds.second } == true
    }
    val totals = monthRows.groupBy { statisticsCategoryName(it.category) }
        .map { (category, rows) -> ExpenseCategoryTotal(category, statisticsCategoryIcon(category), rows.sumOf { it.amount }) }
        .filter { it.amount != 0.0 }.sortedByDescending { it.amount }
    val grandTotal = totals.sumOf { it.amount }

    androidx.activity.compose.BackHandler(enabled = selectedCategory != null) { selectedCategory = null }
    if (selectedCategory != null) {
        val selectedCategoryRows = monthRows.filter {
            statisticsCategoryName(it.category) == selectedCategory
        }
        ExpenseCategoryDetailsScreen(
            category = selectedCategory!!,
            rows = selectedCategoryRows,
            selectedYear = selectedYear,
            selectedMonth = selectedMonth,
            allowEditExpenseCategories = allowEditExpenseCategories,
            onEditExpenseCategory = { row ->
                editingOtherExpense = row
                selectedOtherCategory = statisticsCategoryName(row.category).takeIf { it in editableExpenseCategories } ?: "أخرى"
                otherCategoryMessage = null
            },
            onBack = { selectedCategory = null }
        )
    } else {
    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF2F6F4)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("رجوع", color = FinanceGreen, fontWeight = FontWeight.Bold) }
                Text("الإدارة المالية", color = FinanceMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text("الإحصائيات", color = FinanceDark, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("إجمالي المصروفات حسب التصنيف", color = FinanceMuted, fontSize = 13.sp)
            Spacer(Modifier.height(15.dp))
            Card(
                Modifier.fillMaxWidth().clickable {
                    yearInput = selectedYear.toString()
                    showMonthPicker = true
                },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = FinanceDark)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("إجمالي مصروفات شهر ${statisticsMonthLabel(selectedYear, selectedMonth)}", color = Color(0xFFD7E9E0), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    Text("${statisticsMoney(grandTotal)} جنيه", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(4.dp))
                    Text("اضغط لاختيار شهر وسنة أخرى  •  ${selectedYear}", color = Color(0xFFD7E9E0), fontSize = 11.sp)
                }
            }
            if (loading) {
                Spacer(Modifier.height(14.dp))
                Text("جارٍ تحميل الإحصائيات...", color = FinanceMuted, fontSize = 12.sp)
            }
            if (error != null) {
                Spacer(Modifier.height(12.dp))
                Text("تعذر تحميل الإحصائيات: ${error}", color = Color(0xFFB45309), fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            if (!loading && totals.isEmpty() && error == null) {
                Text("لا توجد مصروفات مسجلة خلال هذا الشهر.", color = FinanceMuted, fontSize = 13.sp)
            }
            totals.chunked(2).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    rowItems.forEach { item ->
                        Card(
                            Modifier.weight(1f).padding(bottom = 9.dp).clickable {
                                selectedCategory = item.name
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 15.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(item.icon, fontSize = 34.sp)
                                Spacer(Modifier.height(7.dp))
                                Text(
                                    item.name,
                                    color = FinanceDark,
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center,
                                    minLines = 2
                                )
                                Spacer(Modifier.height(7.dp))
                                Text(
                                    statisticsMoney(item.amount) + " جنيه",
                                    color = FinanceGreen,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    }

    if (showMonthPicker) {
        AlertDialog(
            onDismissRequest = { showMonthPicker = false },
            title = {
                Text("اختيار الشهر", color = FinanceDark, fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Column {
                    Text("السنة", color = FinanceMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(7.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = {
                            selectedYear = (selectedYear - 1).coerceAtLeast(2000)
                            yearInput = selectedYear.toString()
                        }) { Text("−", fontSize = 23.sp, color = FinanceGreen) }
                        Text(selectedYear.toString(), color = FinanceDark, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                        TextButton(onClick = {
                            selectedYear = (selectedYear + 1).coerceAtMost(2100)
                            yearInput = selectedYear.toString()
                        }) { Text("+", fontSize = 23.sp, color = FinanceGreen) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("رقم الشهر", color = FinanceMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    (1..12).chunked(3).forEach { monthRow ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            monthRow.forEach { monthNumber ->
                                val selected = selectedMonth == monthNumber
                                Button(
                                    onClick = {
                                        selectedMonth = monthNumber
                                        showMonthPicker = false
                                    },
                                    modifier = Modifier.weight(1f).height(45.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selected) FinanceDark else Color(0xFFE6F1EC),
                                        contentColor = if (selected) Color.White else FinanceDark
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(monthNumber.toString(), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMonthPicker = false }) {
                    Text("إغلاق", color = FinanceGreen, fontWeight = FontWeight.Bold)
                }
            },
            containerColor = Color.White
        )
    }

    if (editingOtherExpense != null) {
        val expenseToEdit = editingOtherExpense!!
        AlertDialog(
            onDismissRequest = { if (!savingOtherCategory) editingOtherExpense = null },
            title = { Text("تعديل تصنيف المصروف", color = FinanceDark, fontWeight = FontWeight.ExtraBold) },
            text = {
                Column {
                    Text(expenseToEdit.description, color = FinanceDark, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    Box {
                        Button(
                            onClick = { otherCategoryMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = FinanceGreen)
                        ) { Text("التصنيف: $selectedOtherCategory") }
                        DropdownMenu(
                            expanded = otherCategoryMenuExpanded,
                            onDismissRequest = { otherCategoryMenuExpanded = false }
                        ) {
                            editableExpenseCategories.forEach { target ->
                                DropdownMenuItem(
                                    text = { Text(target) },
                                    onClick = {
                                        selectedOtherCategory = target
                                        otherCategoryMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    if (otherCategoryMessage != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(otherCategoryMessage.orEmpty(), color = Color(0xFFB45309), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !savingOtherCategory && selectedOtherCategory in editableExpenseCategories,
                    onClick = {
                        savingOtherCategory = true
                        FirebaseFirestore.getInstance().collection("expenses").document(expenseToEdit.id)
                            .update("category", selectedOtherCategory)
                            .addOnSuccessListener {
                                savingOtherCategory = false
                                editingOtherExpense = null
                                otherCategoryMessage = null
                            }
                            .addOnFailureListener { failure ->
                                savingOtherCategory = false
                                otherCategoryMessage = "تعذر تعديل التصنيف: " + (failure.localizedMessage ?: "راجع صلاحيات Firestore")
                            }
                    }
                ) { Text(if (savingOtherCategory) "جارٍ الحفظ..." else "حفظ التصنيف", color = FinanceGreen) }
            },
            dismissButton = {
                TextButton(onClick = { if (!savingOtherCategory) editingOtherExpense = null }) {
                    Text("إلغاء", color = FinanceMuted)
                }
            },
            containerColor = Color.White
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExpenseCategoryDetailsScreen(
    category: String,
    rows: List<StatisticsExpenseRow>,
    selectedYear: Int,
    selectedMonth: Int,
    allowEditExpenseCategories: Boolean,
    onEditExpenseCategory: (StatisticsExpenseRow) -> Unit,
    onBack: () -> Unit
) {
    val total = rows.sumOf { it.amount }
    Surface(Modifier.fillMaxSize(), color = Color(0xFFF2F6F4)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("رجوع", color = FinanceGreen, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.weight(1f))
                if (category != "وقود") {
                    Text(statisticsMonthLabel(selectedYear, selectedMonth), color = FinanceMuted, fontSize = 12.sp)
                }
            }
            Text(category, color = FinanceDark, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            if (category != "وقود") {
                Text("تفاصيل مصروفات الشهر", color = FinanceMuted, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = FinanceDark)) {
                    Column(Modifier.padding(15.dp)) {
                        Text("الإجمالي", color = Color(0xFFD7E9E0), fontSize = 13.sp)
                        Text("${statisticsMoney(total)} جنيه", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            when (category) {
                "وقود", "صيانة سيارات", "كارتات ورسوم عبور" -> {
                    StatisticsVehicles.forEach { vehicle ->
                        val vehicleAmount = rows
                            .filter { statisticsVehicleForExpense(category, it) == vehicle.name }
                            .sumOf { it.amount }
                        Card(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White)
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(vehicle.icon, fontSize = 25.sp)
                                    Text(vehicle.name, color = FinanceDark, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                Text("${statisticsMoney(vehicleAmount)} جنيه", color = FinanceGreen, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                    val unassigned = rows.filter { statisticsVehicleForExpense(category, it) == null }
                    if (category != "وقود" && category != "كارتات ورسوم عبور" && unassigned.isNotEmpty()) {
                        Card(Modifier.fillMaxWidth().padding(bottom = 10.dp), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Column(Modifier.padding(14.dp)) {
                                Text("مصروفات لم تُحدد سيارتها", color = FinanceDark, fontWeight = FontWeight.Bold)
                                unassigned.forEach { row ->
                                    Row(Modifier.fillMaxWidth().padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("${row.employeeName}: ${row.description}", Modifier.weight(1f), color = FinanceMuted, fontSize = 11.sp)
                                        Text("${statisticsMoney(row.amount)} ج", color = FinanceDark, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
                "مأكولات ومشروبات", "مواصلات وانتقالات" -> {
                    rows.groupBy { it.employeeName.ifBlank { "موظف غير محدد" } }
                        .map { (employee, items) -> employee to items.sumOf { it.amount } }
                        .sortedByDescending { it.second }
                        .forEach { (employee, amount) ->
                            Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(employee, Modifier.weight(1f), color = FinanceDark, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    Text("${statisticsMoney(amount)} جنيه", color = FinanceGreen, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                }
                else -> {
                    if (category == "أخرى" && allowEditExpenseCategories) {
                        rows.sortedByDescending { it.date?.time ?: 0L }.forEach { row ->
                            Card(
                                Modifier.fillMaxWidth().padding(bottom = 9.dp).combinedClickable(
                                    onClick = {},
                                    onDoubleClick = { onEditExpenseCategory(row) }
                                ),
                                shape = RoundedCornerShape(13.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.White)
                            ) {
                                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(row.description.trim().ifBlank { "مصروف بدون وصف" }, Modifier.weight(1f), color = FinanceDark, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                        Text(
                                            "${statisticsMoney(row.amount)} جنيه",
                                            color = FinanceGreen,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    Text("اضغط مرتين لنقل المصروف إلى تصنيف آخر", color = FinanceMuted, fontSize = 10.sp)
                                }
                            }
                        }
                    } else {
                        rows.groupBy { it.description.trim().ifBlank { "تفاصيل غير محددة" } }
                            .map { (subcategory, items) -> subcategory to items.sortedByDescending { it.date?.time ?: 0L } }
                            .sortedByDescending { entry -> entry.second.sumOf { it.amount } }
                            .forEach { (subcategory, items) ->
                                Card(
                                    Modifier.fillMaxWidth().padding(bottom = 9.dp),
                                    shape = RoundedCornerShape(13.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.White)
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(subcategory, Modifier.weight(1f), color = FinanceDark, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                            Text(
                                                "${statisticsMoney(items.sumOf { it.amount })} جنيه",
                                                color = FinanceGreen,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }
                            }
                    }
                }
            }
            if (allowEditExpenseCategories && category != "أخرى" && rows.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("نقل مصروف إلى تصنيف آخر", color = FinanceDark, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text("اختر المصروف المطلوب ثم اضغط نقل التصنيف.", color = FinanceMuted, fontSize = 11.sp)
                Spacer(Modifier.height(7.dp))
                rows.sortedByDescending { it.date?.time ?: 0L }.forEach { row ->
                    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.description.trim().ifBlank { "مصروف بدون وصف" }, color = FinanceDark, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text("${statisticsMoney(row.amount)} جنيه", color = FinanceGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            TextButton(onClick = { onEditExpenseCategory(row) }) { Text("نقل التصنيف", color = FinanceGreen, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
            if (rows.isEmpty()) Text("لا توجد مصروفات لهذا التصنيف خلال الشهر.", color = FinanceMuted, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
        }
    }
}


package com.alsalama.custody

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

private data class MonthExpense(val id: String, val employee: String, val description: String, val category: String, val amount: Double, val date: Date)
private data class MonthMovement(val id: String, val employee: String, val type: String, val amount: Double, val expenseId: String?, val direction: String?, val date: Date, val finalSettlement: Boolean)
private data class MonthBalance(val employee: String, val funding: Double, val expenses: Double, val returned: Double, val reimbursements: Double, val remaining: Double, val start: Date)
private data class MonthAdvance(val id: String, val amount: Double, val legacy: Boolean)

private val MonthPeople = listOf("عمرو سامي", "عبدالله", "أحمد حسن", "أحمد حمدي", "محمد السيد", "أحمد ياسر")
private val MonthGreen = Color(0xFF176B55)
private val MonthDark = Color(0xFF153F35)

private fun monthDate(d: DocumentSnapshot, field: String): Date? =
    d.getTimestamp(field)?.toDate() ?: (d.get(field) as? Date)

private fun monthCreated(d: DocumentSnapshot): Date? =
    d.getTimestamp("createdAt")?.toDate() ?: d.getTimestamp("createdAtLocal")?.toDate() ?: (d.get("createdAtLocal") as? Date)

private fun monthAliases(name: String) = if (name == "عمرو سامي") listOf("عمرو سامي", "عمرو") else listOf(name)
private fun monthMoney(value: Double) = java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols(Locale.US)).format(value)

@Composable
internal fun MonthlyClosingScreen(createdBy: String, onBack: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    var expenseDocs by remember { mutableStateOf<List<DocumentSnapshot>>(emptyList()) }
    var movementDocs by remember { mutableStateOf<List<DocumentSnapshot>>(emptyList()) }
    var periodDocs by remember { mutableStateOf<List<DocumentSnapshot>>(emptyList()) }
    var advanceDocs by remember { mutableStateOf<List<DocumentSnapshot>>(emptyList()) }
    var archiveDocs by remember { mutableStateOf<List<DocumentSnapshot>>(emptyList()) }
    var closingDocs by remember { mutableStateOf<List<DocumentSnapshot>>(emptyList()) }
    var loaded by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val cutoff = remember {
        Calendar.getInstance(TimeZone.getTimeZone("Africa/Cairo")).apply {
            set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.time
    }
    val previousStart = remember(cutoff) {
        Calendar.getInstance(TimeZone.getTimeZone("Africa/Cairo")).apply { time = cutoff; add(Calendar.MONTH, -1) }.time
    }
    val monthKey = remember(previousStart) { SimpleDateFormat("yyyy-MM", Locale.US).format(previousStart) }
    val monthLabel = remember(previousStart) {
        SimpleDateFormat("MMMM yyyy", Locale("ar", "EG")).apply { timeZone = TimeZone.getTimeZone("Africa/Cairo") }.format(previousStart)
    }

    DisposableEffect(Unit) {
        val regs = mutableListOf<ListenerRegistration>()
        fun listen(name: String, receive: (List<DocumentSnapshot>) -> Unit) {
            regs += db.collection(name).addSnapshotListener { snap, e ->
                if (e != null) error = e.localizedMessage ?: "تعذر تحميل البيانات"
                else if (snap != null) receive(snap.documents)
                loaded++
            }
        }
        listen("expenses") { expenseDocs = it }
        listen("custody_transactions") { movementDocs = it }
        listen("custody_periods") { periodDocs = it }
        listen("worker_advances") { advanceDocs = it }
        listen("worker_advance_archives") { archiveDocs = it }
        listen("monthly_closings") { closingDocs = it }
        onDispose { regs.forEach { it.remove() } }
    }

    val expenses = expenseDocs.mapNotNull { d ->
        val date = monthCreated(d) ?: return@mapNotNull null
        if (d.getString("status") != "active" || isWorkerAdvanceExpense(d.getString("expenseType"), d.getString("category"), d.getString("description"))) return@mapNotNull null
        MonthExpense(d.id, d.getString("employeeName").orEmpty(), d.getString("description").orEmpty(), d.getString("category").orEmpty(), (d.get("amount") as? Number)?.toDouble() ?: 0.0, date)
    }
    val movements = movementDocs.mapNotNull { d ->
        val date = monthCreated(d) ?: return@mapNotNull null
        if (d.getString("status") != "active") return@mapNotNull null
        MonthMovement(d.id, d.getString("employeeName").orEmpty(), d.getString("type").orEmpty(), (d.get("amount") as? Number)?.toDouble() ?: 0.0, d.getString("expenseId"), d.getString("settlementDirection"), date, d.getBoolean("settlementFinal") == true)
    }
    val lastClosed = MonthPeople.associateWith { person ->
        val aliases = monthAliases(person)
        periodDocs.filter { it.getString("employeeName") in aliases }
            .mapNotNull { monthDate(it, "closedAtLocal") ?: monthDate(it, "closedAt") }
            .maxByOrNull { it.time } ?: Date(0)
    }
    val balances = MonthPeople.mapNotNull { person ->
        val aliases = monthAliases(person)
        val after = lastClosed[person] ?: Date(0)
        val personExpenses = expenses.filter { it.employee in aliases && it.date.after(after) && it.date.before(cutoff) }
        val personMovements = movements.filter { it.employee in aliases && !it.finalSettlement && it.date.after(after) && it.date.before(cutoff) }
        val funding = personMovements.filter { it.type == "funding" }.sumOf { it.amount }
        val returned = personMovements.filter { it.type == "return" && it.direction != "factory_pays_employee" }.sumOf { it.amount }
        val reimbursements = personMovements.filter { it.type == "return" && it.direction == "factory_pays_employee" }.sumOf { it.amount }
        val linked = personMovements.filter { it.type == "expense" }.mapNotNull { it.expenseId }.toSet()
        val expenseTotal = personMovements.filter { it.type == "expense" }.sumOf { it.amount } + personExpenses.filter { it.id !in linked }.sumOf { it.amount }
        val dates = personExpenses.map { it.date } + personMovements.map { it.date }
        if (dates.isEmpty()) null else MonthBalance(person, funding, expenseTotal, returned, reimbursements, funding - expenseTotal - returned + reimbursements, dates.minByOrNull { it.time } ?: previousStart)
    }

    val archivedLegacy = archiveDocs.filter { it.getBoolean("undone") != true }
        .flatMap { (it.get("legacyExpenseIds") as? List<*>)?.filterIsInstance<String>().orEmpty() }.toSet()
    val advances = buildList {
        advanceDocs.forEach { d ->
            val date = monthCreated(d) ?: return@forEach
            if (d.getBoolean("cleared") != true && date.before(cutoff)) add(MonthAdvance(d.id, (d.get("amount") as? Number)?.toDouble() ?: 0.0, false))
        }
        expenseDocs.forEach { d ->
            val date = monthCreated(d) ?: return@forEach
            if (d.id !in archivedLegacy && d.getString("status") == "active" && date.before(cutoff) &&
                isWorkerAdvanceExpense(d.getString("expenseType"), d.getString("category"), d.getString("description"))) {
                add(MonthAdvance(d.id, (d.get("amount") as? Number)?.toDouble() ?: 0.0, true))
            }
        }
    }.distinctBy { it.id }

    val reportRows = expenses.filter { !it.date.before(previousStart) && it.date.before(cutoff) }
    val reportIds = reportRows.map { it.id }.toSet()
    val extraLedger = movements.filter { it.type == "expense" && !it.finalSettlement && !it.date.before(previousStart) && it.date.before(cutoff) && (it.expenseId == null || it.expenseId !in reportIds) }
    val reportExpenses = reportRows.sumOf { it.amount } + extraLedger.sumOf { it.amount }
    val reportFunding = movements.filter { it.type == "funding" && !it.date.before(previousStart) && it.date.before(cutoff) }.sumOf { it.amount }
    val employeeTotals = (reportRows.groupBy { it.employee }.mapValues { it.value.sumOf { row -> row.amount } }.toMutableMap())
    extraLedger.forEach { employeeTotals[it.employee] = (employeeTotals[it.employee] ?: 0.0) + it.amount }
    val categoryTotals = reportRows.groupBy { row ->
        row.category.ifBlank { classifyExpense(row.description).category }.ifBlank { "أخرى" }
    }.mapValues { it.value.sumOf { row -> row.amount } }.filterValues { it > 0.0 }.toSortedMap()
    val exists = closingDocs.any { it.id == monthKey }
    val hasActivity = balances.isNotEmpty() || advances.isNotEmpty()
    val isLoading = loaded < 6

    BackHandler { onBack() }
    Surface(Modifier.fillMaxSize(), color = Color(0xFFF2F6F4)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp)) {
            TextButton(onClick = onBack) { Text("رجوع", color = MonthGreen, fontWeight = FontWeight.Bold) }
            Text("تصفية شهر " + monthLabel, color = MonthDark, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("هنقفل عهد الشهر اللي فات ونبدأ دورة جديدة. البيانات القديمة هتفضل محفوظة ومش هتتمسح.", color = Color(0xFF718079), fontSize = 14.sp)
            Spacer(Modifier.height(14.dp))
            if (isLoading) {
                Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MonthGreen) }
            } else {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MonthDark), shape = RoundedCornerShape(15.dp)) {
                    Column(Modifier.padding(15.dp)) {
                        Text("إجمالي التمويل شهر " + monthLabel, color = Color(0xFFD7E9E0), fontWeight = FontWeight.Bold)
                        Text(monthMoney(reportFunding) + " جنيه", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(7.dp))
                        Text("إجمالي المصروفات", color = Color(0xFFD7E9E0), fontWeight = FontWeight.Bold)
                        Text(monthMoney(reportExpenses) + " جنيه", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("مصروفات الموظفين", color = MonthDark, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                employeeTotals.filterValues { it > 0.0 }.toSortedMap().forEach { (name, amount) -> MonthSummaryLine(name, amount) }
                Text("التصنيفات", color = MonthDark, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                categoryTotals.toList().sortedByDescending { it.second }.forEach { MonthSummaryLine("إجمالي " + it.first, it.second) }
                if (balances.isNotEmpty()) {
                    Text("العهد اللي هتتقفل", color = MonthDark, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    balances.forEach { MonthSummaryLine(it.employee, it.remaining) }
                }
                if (advances.isNotEmpty()) MonthSummaryLine("سلف العمال", advances.sumOf { it.amount })
                if (exists || done) Text("شهر " + monthLabel + " اتصفّى بالفعل.", color = MonthGreen, fontWeight = FontWeight.Bold)
                else if (!hasActivity) Text("مفيش رصيد عهد أو سلف محتاج تصفية دلوقتي.", color = MonthGreen, fontWeight = FontWeight.Bold)
                if (error != null) Text(error.orEmpty(), color = Color(0xFFB42318))
                if (message != null) Text(message.orEmpty(), color = MonthGreen, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { confirm = true }, enabled = !saving && !exists && !done && hasActivity && createdBy == "سامي هنداوي", modifier = Modifier.fillMaxWidth().height(54.dp), colors = ButtonDefaults.buttonColors(containerColor = MonthGreen)) {
                    Text(if (saving) "جارٍ التصفية..." else "تصفية جميع العهد الآن", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth(), enabled = !saving) { Text("لاحقًا", color = Color(0xFF718079)) }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { if (!saving) confirm = false },
            title = { Text("متأكد إنك عايز تصفي الشهر؟", color = MonthDark, fontWeight = FontWeight.ExtraBold) },
            text = { Text("بمجرد التأكيد، أرصدة العهد والسلف القديمة هتتقفل، والبيانات هتفضل محفوظة في السجل والتقرير الشهري. مصاريف الشهر الجديد هتفضل موجودة وتبدأ دورة جديدة. مفيش أي بيانات هتتمسح.", color = Color(0xFF718079), lineHeight = 23.sp) },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    if (saving || exists) return@TextButton
                    val opCount = balances.size + balances.count { kotlin.math.abs(it.remaining) > 0.009 } + advances.count { !it.legacy } + if (advances.isNotEmpty()) 1 else 0
                    if (opCount > 490) { error = "عدد السجلات كبير جدًا للتصفية الآمنة مرة واحدة."; confirm = false; return@TextButton }
                    saving = true
                    error = null
                    val batch = db.batch()
                    balances.forEach { balance ->
                        val periodId = UUID.randomUUID().toString()
                        batch.set(db.collection("custody_periods").document(periodId), mapOf(
                            "employeeName" to balance.employee, "title" to ("تصفية شهر " + monthLabel),
                            "startAt" to balance.start, "closedAt" to FieldValue.serverTimestamp(),
                            "closedAtLocal" to cutoff, "funding" to balance.funding, "expenses" to balance.expenses,
                            "remaining" to balance.remaining, "settlementAmount" to kotlin.math.abs(balance.remaining),
                            "createdBy" to createdBy, "createdAt" to FieldValue.serverTimestamp(), "monthKey" to monthKey
                        ))
                        if (kotlin.math.abs(balance.remaining) > 0.009) {
                            batch.set(db.collection("custody_transactions").document(UUID.randomUUID().toString()), mapOf(
                                "type" to "return", "employeeName" to balance.employee, "amount" to kotlin.math.abs(balance.remaining),
                                "currency" to "EGP", "createdBy" to createdBy, "createdAt" to FieldValue.serverTimestamp(),
                                "createdAtLocal" to cutoff, "status" to "active", "notes" to ("تصفية شهرية - " + monthLabel),
                                "settlementFinal" to true, "settlementDirection" to if (balance.remaining < 0) "factory_pays_employee" else "employee_pays_factory",
                                "periodId" to periodId
                            ))
                        }
                    }
                    if (advances.isNotEmpty()) {
                        val archiveId = UUID.randomUUID().toString()
                        val actual = advances.filterNot { it.legacy }
                        val legacy = advances.filter { it.legacy }.map { it.id }
                        batch.set(db.collection("worker_advance_archives").document(archiveId), mapOf(
                            "advanceIds" to actual.map { it.id }, "legacyExpenseIds" to legacy,
                            "total" to advances.sumOf { it.amount }, "count" to advances.size,
                            "createdBy" to createdBy, "createdAt" to FieldValue.serverTimestamp(),
                            "createdAtLocal" to Date(), "undone" to false, "monthKey" to monthKey
                        ))
                        actual.forEach { row ->
                            batch.update(db.collection("worker_advances").document(row.id), mapOf(
                                "cleared" to true, "archiveId" to archiveId, "clearedAt" to FieldValue.serverTimestamp()
                            ))
                        }
                    }
                    val employeeReport = employeeTotals.filterValues { it > 0.0 }.map { mapOf("employee" to it.key, "amount" to it.value) }
                    val categoryReport = categoryTotals.map { mapOf("category" to it.key, "amount" to it.value) }
                    batch.set(db.collection("monthly_closings").document(monthKey), mapOf(
                        "monthKey" to monthKey, "monthLabel" to monthLabel, "fundingTotal" to reportFunding,
                        "expensesTotal" to reportExpenses, "employeeTotals" to employeeReport,
                        "categoryTotals" to categoryReport, "advanceTotal" to advances.sumOf { it.amount },
                        "createdBy" to createdBy, "createdAt" to FieldValue.serverTimestamp(),
                        "createdAtLocal" to Date(), "cutoffAt" to cutoff
                    ))
                    batch.commit().addOnSuccessListener {
                        saving = false; done = true; confirm = false
                        message = "تمام، شهر " + monthLabel + " اتصفّى والبيانات القديمة اتحفظت في السجل."
                        SalamaPush.notifyEvent("monthly_report", monthKey)
                        playSalamaSuccessSound()
                    }.addOnFailureListener { failure ->
                        saving = false
                        error = "التصفية ماكملتش: " + (failure.localizedMessage ?: "راجع الاتصال وحاول تاني.")
                    }
                }) { Text("أيوه، صفّي الشهر", color = Color(0xFFB83232), fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { if (!saving) confirm = false }) { Text("لأ، رجوع", color = MonthGreen) } },
            containerColor = Color.White
        )
    }
}

@Composable
private fun MonthSummaryLine(label: String, amount: Double) {
    Card(Modifier.fillMaxWidth().padding(bottom = 6.dp), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(11.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = MonthDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(monthMoney(amount) + " جنيه", color = MonthGreen, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

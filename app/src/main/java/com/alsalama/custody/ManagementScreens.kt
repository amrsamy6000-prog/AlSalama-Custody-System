package com.alsalama.custody

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val MgGreen = Color(0xFF176B55)
private val MgDark = Color(0xFF153F35)
private val MgMuted = Color(0xFF718079)
private val MgBg = Color(0xFFF2F6F4)

private data class ManagedExpense(
    val id: String, val employee: String, val recorder: String, val description: String,
    val amount: Double, val category: String, val review: Boolean, val date: Date?,
    val status: String = "active"
)
private data class ManagedMovement(
    val id: String, val employee: String, val type: String, val amount: Double,
    val notes: String, val expenseId: String?, val settlementDirection: String?, val date: Date?
)
private fun mgDate(d: DocumentSnapshot): Date? =
    (d.getTimestamp("createdAt") ?: d.getTimestamp("createdAtLocal"))?.toDate()
        ?: (d.get("createdAtLocal") as? Date)
private fun mgMoney(v: Double) = BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
private data class ClosedCustodyPeriod(val id: String, val employee: String, val startAt: Date?, val closedAt: Date?, val funding: Double, val expenses: Double, val remaining: Double)
private fun periodDate(d: DocumentSnapshot, field: String): Date? =
    (d.getTimestamp(field)?.toDate() ?: (d.get(field) as? Date))
private fun mgDateLabel(d: Date?) = d?.let { SimpleDateFormat("yyyy/MM/dd - hh:mm a", Locale.US).format(it) } ?: "—"
private fun dNotFinalSettlement(d: DocumentSnapshot) = d.getBoolean("settlementFinal") != true
private fun mgMovementName(t: String, direction: String? = null) = when {
    t == "return" && direction == "factory_pays_employee" -> "صرف مستحقات موظف"
    t == "funding" -> "تمويل عهدة"
    t == "expense" -> "مصروف"
    t == "return" -> "رد مبلغ / تصفية"
    else -> "حركة مالية"
}

@Composable
internal fun ManagedExpensesScreen(title: String, allowedEmployees: List<String>?, reviewOnly: Boolean, onBack: () -> Unit, historyMode: Boolean = false, canReview: Boolean = false) {
    if (reviewOnly && canReview) {
        FastExpenseReviewScreen(onBack = onBack, allowedEmployees = allowedEmployees)
        return
    }
    var expenses by remember { mutableStateOf<List<ManagedExpense>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var onlyReview by remember { mutableStateOf(reviewOnly) }
    var employee by remember { mutableStateOf("الكل") }
    var expandedReviewId by remember { mutableStateOf<String?>(null) }
    var selectedReviewCategory by remember { mutableStateOf("أخرى") }
    var savingReview by remember { mutableStateOf(false) }
    var reviewMessage by remember { mutableStateOf<String?>(null) }
    val reviewCategories = listOf(
        "مأكولات ومشروبات", "مواصلات وانتقالات", "وقود", "صيانة سيارات",
        "مستلزمات إنتاج", "خامات", "تشغيل ومصنعية", "كارتات ورسوم عبور", "نقل وشحن", "أخرى"
    )
    DisposableEffect(allowedEmployees) {
        val listener = FirebaseFirestore.getInstance().collection("expenses").addSnapshotListener { snap, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل المصروفات"; loading = false }
            else if (snap != null) {
                expenses = snap.documents.filter { (historyMode || it.getString("status") == "active") &&
                    !isWorkerAdvanceExpense(it.getString("expenseType"), it.getString("category"), it.getString("description")) &&
                    (allowedEmployees == null || it.getString("employeeName") in allowedEmployees) }
                    .map { d -> ManagedExpense(d.id, d.getString("employeeName").orEmpty(),
                        d.getString("recordedBy") ?: d.getString("createdBy") ?: d.getString("employeeName").orEmpty(),
                        d.getString("description").orEmpty(), (d.get("amount") as? Number)?.toDouble() ?: 0.0,
                        d.getString("category").orEmpty().ifBlank { "أخرى" },
                        d.getBoolean("needsManagerReview") == true || d.getString("reviewStatus") == "pending", mgDate(d),
                        d.getString("status").orEmpty()) }
                    .sortedByDescending { it.date ?: Date(0) }
                loading = false; error = null
            }
        }
        onDispose { listener.remove() }
    }
    val employees = listOf("الكل") + expenses.map { it.employee }.distinct().sorted()
    val result = expenses.filter { item ->
        (employee == "الكل" || item.employee == employee) && (!onlyReview || item.review) &&
            listOf(item.employee, item.recorder, item.description, item.category, mgMoney(item.amount),
                mgDateLabel(item.date), item.status)
                .joinToString(" ").contains(search.trim(), true)
    }
    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().padding(15.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("رجوع", color = MgGreen) }
                Text(title, color = MgDark, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            }
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(if (historyMode) "ابحث باسم المصروف أو الوصف أو المبلغ أو التاريخ" else "بحث بالموظف أو البيان أو المبلغ") })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onlyReview = false }) { Text(if (!onlyReview) "✓ الكل" else "الكل", color = MgGreen) }
                TextButton(onClick = { onlyReview = true }) { Text(if (onlyReview) "✓ تحتاج مراجعة" else "تحتاج مراجعة", color = Color(0xFF9A6718)) }
            }
            if (employees.size > 2) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                employees.forEach { name -> TextButton(onClick = { employee = name }) {
                    Text(if (employee == name) "• " + name else name, color = if (employee == name) MgGreen else MgMuted)
                } }
            }
            Text("النتائج: " + result.size + "   •   تحتاج مراجعة: " + expenses.count { it.review }, color = MgMuted, fontSize = 11.sp)
            if (reviewMessage != null) Text(reviewMessage.orEmpty(), color = MgGreen, fontSize = 12.sp)
            if (onlyReview) Text("مراجعة إدارية للقيود غير المصنفة. القيد الأصلي محفوظ ولا يتم تعديله أو حذفه.", color = Color(0xFF8A641F), fontSize = 11.sp)
            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MgGreen) }
                error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("تعذر التحميل: " + error, color = Color(0xFFB45309), textAlign = TextAlign.Center) }
                result.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (onlyReview) "لا توجد مصروفات تحتاج مراجعة" else "لا توجد نتائج", color = MgMuted) }
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(result, key = { it.id }) { item ->
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(item.employee, color = MgDark, fontWeight = FontWeight.Bold)
                                    Text(mgMoney(item.amount) + " جنيه", color = MgGreen, fontWeight = FontWeight.ExtraBold)
                                }
                                Text(item.description, color = MgDark, fontSize = 14.sp)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(item.category, color = MgMuted, fontSize = 11.sp)
                                    if (item.review) Text("تحتاج مراجعة", color = Color(0xFF9A6718), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Text("التاريخ: " + mgDateLabel(item.date), color = MgMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("سجله: " + item.recorder + "  •  " + item.category +
                                    if (historyMode) "  •  " + (if (item.status == "settled") "تمت التسوية" else "نشط") else "",
                                    color = MgMuted, fontSize = 10.sp)
                                if (item.review && canReview) {
                                    Spacer(Modifier.height(8.dp))
                                    Box {
                                        OutlinedButton(onClick = {
                                            expandedReviewId = item.id
                                            selectedReviewCategory = item.category.takeIf { it in reviewCategories } ?: "أخرى"
                                        }, modifier = Modifier.fillMaxWidth()) {
                                            Text("اختيار التصنيف: " + selectedReviewCategory)
                                        }
                                        DropdownMenu(
                                            expanded = expandedReviewId == item.id,
                                            onDismissRequest = { expandedReviewId = null }
                                        ) {
                                            reviewCategories.forEach { category ->
                                                DropdownMenuItem(
                                                    text = { Text(category) },
                                                    onClick = {
                                                        selectedReviewCategory = category
                                                        expandedReviewId = null
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            savingReview = true
                                            reviewMessage = null
                                            FirebaseFirestore.getInstance().collection("expenses").document(item.id)
                                                .update(
                                                    mapOf(
                                                        "category" to selectedReviewCategory,
                                                        "needsManagerReview" to false,
                                                        "reviewStatus" to "reviewed"
                                                    )
                                                )
                                                .addOnSuccessListener {
                                                    savingReview = false
                                                    reviewMessage = "تم اعتماد التصنيف وتحديث المصروف."
                                                }
                                                .addOnFailureListener { failure ->
                                                    savingReview = false
                                                    reviewMessage = "تعذر اعتماد التصنيف: " + (failure.localizedMessage ?: "راجع صلاحيات Firestore")
                                                }
                                        },
                                        enabled = !savingReview && selectedReviewCategory in reviewCategories,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(containerColor = MgGreen)
                                    ) {
                                        Text(if (savingReview) "جارٍ الاعتماد..." else "اعتماد التصنيف")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}



@Composable
private fun FastExpenseReviewScreen(onBack: () -> Unit, allowedEmployees: List<String>?) {
    val categories = listOf(
        "مأكولات ومشروبات", "مواصلات وانتقالات", "وقود", "صيانة سيارات",
        "مستلزمات إنتاج", "خامات", "تشغيل ومصنعية", "كارتات ورسوم عبور", "نقل وشحن", "أخرى"
    )
    var pending by remember { mutableStateOf<List<ManagedExpense>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(allowedEmployees) {
        val listener = FirebaseFirestore.getInstance().collection("expenses").addSnapshotListener { snap, failure ->
            if (failure != null) {
                error = failure.localizedMessage ?: "تعذر تحميل المصروفات"
                loading = false
            } else if (snap != null) {
                pending = snap.documents
                    .filter { d ->
                        d.getString("status") == "active" &&
                            !isWorkerAdvanceExpense(d.getString("expenseType"), d.getString("category"), d.getString("description")) &&
                            d.getBoolean("needsManagerReview") == true &&
                            (allowedEmployees == null || d.getString("employeeName") in allowedEmployees)
                    }
                    .map { d ->
                        ManagedExpense(
                            d.id,
                            d.getString("employeeName").orEmpty(),
                            d.getString("recordedBy") ?: d.getString("createdBy") ?: d.getString("employeeName").orEmpty(),
                            d.getString("description").orEmpty(),
                            (d.get("amount") as? Number)?.toDouble() ?: 0.0,
                            d.getString("category").orEmpty(),
                            true,
                            mgDate(d),
                            d.getString("status").orEmpty()
                        )
                    }
                    .sortedBy { it.date ?: Date(0) }
                loading = false
                error = null
            }
        }
        onDispose { listener.remove() }
    }

    val current = pending.firstOrNull()
    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                    Text("رجوع", color = MgGreen, fontSize = 15.sp)
                }
                Text("مراجعة التصنيف", color = MgDark, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text("المتبقي: ${pending.size} مصروف", color = MgGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MgGreen)
                }
                error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("تعذر تحميل المصروفات: $error", color = Color(0xFFB42318), textAlign = TextAlign.Center)
                }
                current == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("ممتاز! مفيش مصروفات البرنامج عجز عن تصنيفها", color = MgGreen,
                        fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
                else -> {
                    Spacer(Modifier.height(20.dp))
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(18.dp)) {
                            Text(
                                current.description.ifBlank { "مصروف بدون وصف" },
                                color = MgDark,
                                fontSize = 27.sp,
                                lineHeight = 35.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(current.employee, color = MgMuted, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                    Text("اختار التصنيف الصحيح", color = MgDark, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (selectedCategory == null) "اضغط على التصنيف مرة لاختياره، واضغط عليه مرة ثانية للتأكيد"
                        else "تم اختيار «$selectedCategory» — اضغط عليه مرة ثانية للحفظ",
                        color = MgMuted, fontSize = 12.sp, lineHeight = 19.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    categories.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { category ->
                                val selected = selectedCategory == category
                                Button(
                                    onClick = {
                                        if (saving) return@Button
                                        if (!selected) {
                                            selectedCategory = category
                                            saveError = null
                                        } else {
                                            saving = true
                                            saveError = null
                                            FirebaseFirestore.getInstance().collection("expenses")
                                                .document(current.id)
                                                .update(
                                                    mapOf(
                                                        "category" to category,
                                                        "needsManagerReview" to false,
                                                        "reviewStatus" to "reviewed"
                                                    )
                                                )
                                                .addOnSuccessListener {
                                                    pending = pending.filterNot { it.id == current.id }
                                                    selectedCategory = null
                                                    saving = false
                                                }
                                                .addOnFailureListener { failure ->
                                                    saving = false
                                                    saveError = "تعذر حفظ التصنيف: " +
                                                        (failure.localizedMessage ?: "راجع صلاحيات الحساب")
                                                }
                                        }
                                    },
                                    enabled = !saving,
                                    modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selected) MgDark else MgGreen
                                    )
                                ) {
                                    Text(
                                        if (selected) "✓ $category — تأكيد" else category,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (saving) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = MgGreen, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("جارٍ حفظ التصنيف...", color = MgGreen, fontSize = 13.sp)
                        }
                    }
                    if (saveError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(saveError.orEmpty(), color = Color(0xFFB42318), fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CustodySettlementScreen(employee: String, createdBy: String, onBack: () -> Unit) {
    val employeeAliases = if (employee == "عمرو") listOf("عمرو", "عمرو سامي") else listOf(employee)
    val canonicalEmployee = if (employee == "عمرو") "عمرو سامي" else employee
    var expenses by remember(employee) { mutableStateOf<List<ManagedExpense>>(emptyList()) }
    var movements by remember(employee) { mutableStateOf<List<ManagedMovement>>(emptyList()) }
    var closedPeriods by remember(employee) { mutableStateOf<List<ClosedCustodyPeriod>>(emptyList()) }
    var loading by remember(employee) { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var settlementCompleted by remember(employee) { mutableStateOf(false) }
    var showConfirmSettlement by remember(employee) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    DisposableEffect(employee) {
        val db = FirebaseFirestore.getInstance()
        val a = db.collection("expenses").addSnapshotListener { snap, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل المصروفات"; loading = false }
            else if (snap != null) {
                expenses = snap.documents.filter { it.getString("employeeName") in employeeAliases && it.getString("status") == "active" &&
                    !isWorkerAdvanceExpense(it.getString("expenseType"), it.getString("category"), it.getString("description")) }
                    .map { d -> ManagedExpense(d.id, employee, "", d.getString("description").orEmpty(),
                        (d.get("amount") as? Number)?.toDouble() ?: 0.0, d.getString("category").orEmpty(),
                        d.getBoolean("needsManagerReview") == true, mgDate(d)) }
                loading = false
            }
        }
        val c = db.collection("custody_periods").addSnapshotListener { snap, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل العهد المغلقة" }
            else if (snap != null) {
                closedPeriods = snap.documents.filter { it.getString("employeeName") in employeeAliases }
                    .map { d -> ClosedCustodyPeriod(d.id, employee, periodDate(d, "startAt"), periodDate(d, "closedAtLocal") ?: periodDate(d, "closedAt"),
                        (d.get("funding") as? Number)?.toDouble() ?: 0.0, (d.get("expenses") as? Number)?.toDouble() ?: 0.0,
                        (d.get("remaining") as? Number)?.toDouble() ?: 0.0) }
                    .sortedByDescending { it.startAt ?: Date(0) }
            }
        }
        val b = db.collection("custody_transactions").addSnapshotListener { snap, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل الحركات"; loading = false }
            else if (snap != null) {
                movements = snap.documents.filter { it.getString("employeeName") in employeeAliases && it.getString("status") == "active" && dNotFinalSettlement(it) }
                    .map { d -> ManagedMovement(d.id, employee, d.getString("type").orEmpty(),
                        (d.get("amount") as? Number)?.toDouble() ?: 0.0, d.getString("notes").orEmpty(),
                        d.getString("expenseId"), d.getString("settlementDirection"), mgDate(d)) }
                loading = false
            }
        }
        onDispose { a.remove(); b.remove(); c.remove() }
    }
    val lastClosedAt = closedPeriods.maxOfOrNull { it.closedAt?.time ?: 0L } ?: 0L
    val activeMovements = movements.filter { (it.date?.time ?: 0L) > lastClosedAt }
    val activeExpenses = expenses.filter { (it.date?.time ?: 0L) > lastClosedAt }
    val linkedIds = activeMovements.filter { it.type == "expense" }.mapNotNull { it.expenseId }.toSet()
    val funding = activeMovements.filter { it.type == "funding" }.sumOf { it.amount }
    val returned = activeMovements.filter { it.type == "return" && it.settlementDirection != "factory_pays_employee" }.sumOf { it.amount }
    val reimbursements = activeMovements.filter { it.type == "return" && it.settlementDirection == "factory_pays_employee" }.sumOf { it.amount }
    val ledgerExpense = activeMovements.filter { it.type == "expense" }.sumOf { it.amount }
    val totalExpenses = ledgerExpense + activeExpenses.filter { it.id !in linkedIds }.sumOf { it.amount }
    val remaining = funding - totalExpenses - returned + reimbursements
    val settlementAmount = kotlin.math.abs(remaining)
    val hasActiveCustody = funding > 0.009 || totalExpenses > 0.009 || returned > 0.009 || reimbursements > 0.009
    val hasSettlement = hasActiveCustody && !settlementCompleted
    val employeeIsOwed = remaining < -0.009
    val settlementColor = if (employeeIsOwed) Color(0xFFB42318) else Color(0xFF16804A)

    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp)) {
            TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                Text("رجوع", color = MgGreen, fontSize = 15.sp)
            }
            Text("تصفية عهدة $employee", color = MgDark, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            if (loading) {
                Box(Modifier.fillMaxWidth().height(90.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MgGreen)
                }
            } else {
                SummaryLine("إجمالي التمويل", if (settlementCompleted) 0.0 else funding)
                SummaryLine("إجمالي المصروفات", if (settlementCompleted) 0.0 else totalExpenses)
                SummaryLine("الرصيد المتبقي", if (settlementCompleted) 0.0 else remaining, true)
                Spacer(Modifier.height(12.dp))
                if (hasSettlement) {
                    Text(
                        if (settlementAmount <= 0.009) "العهدة متوازنة وجاهزة للإغلاق"
                        else if (employeeIsOwed) "مستحقات $employee: -${mgMoney(settlementAmount)} جنيه"
                        else "المطلوب من $employee: ${mgMoney(settlementAmount)} جنيه",
                        color = if (settlementAmount <= 0.009) MgGreen else settlementColor,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { if (!saving && hasSettlement) showConfirmSettlement = true },
                        enabled = !saving && hasSettlement,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MgGreen)
                    ) {
                        Text(if (saving) "جارٍ الحفظ..." else "تأكيد إغلاق العهدة", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        if (settlementCompleted) "تمت التصفية" else "لا يوجد مبلغ متبقٍ للتصفية",
                        color = MgGreen, fontSize = 16.sp, fontWeight = FontWeight.Medium
                    )
                }
                if (settlementCompleted) {
                    Spacer(Modifier.height(12.dp))
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F4EC)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                Modifier.size(54.dp).background(Color(0xFF16804A), RoundedCornerShape(27.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("✓", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("تمت تصفية العهدة بنجاح", color = Color(0xFF176B45), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text("تم حفظ التصفية وأصبحت الأرصدة صفرًا", color = MgDark, fontSize = 13.sp)
                        }
                    }
                }
                if (message != null && !settlementCompleted) {
                    Spacer(Modifier.height(8.dp))
                    Text(message.orEmpty(), color = Color(0xFFB42318), fontSize = 13.sp)
                }
            }
            if (error != null) Text(error.orEmpty(), color = Color(0xFFB45309), fontSize = 13.sp)
        }
    }
    if (showConfirmSettlement) {
        AlertDialog(
            onDismissRequest = { if (!saving) showConfirmSettlement = false },
            title = { Text("تأكيد تصفية العهدة", color = MgDark, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    when {
                        employeeIsOwed -> "مستحقات $employee على المصنع: -${mgMoney(settlementAmount)} جنيه. هل تؤكد تسجيل وصرف مستحقات الموظف وإغلاق العهدة؟"
                        settlementAmount > 0.009 -> "المبلغ المطلوب رده من $employee: ${mgMoney(settlementAmount)} جنيه. هل تؤكد التصفية؟"
                        else -> "هل تؤكد إغلاق العهدة المتوازنة؟"
                    },
                    color = if (employeeIsOwed) Color(0xFFB42318) else MgDark,
                    fontWeight = FontWeight.SemiBold
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !saving,
                    onClick = {
                        if (!saving && hasSettlement) {
                            showConfirmSettlement = false
                            saving = true
                            val db = FirebaseFirestore.getInstance()
                            val closedAt = Date()
                            val startAt = activeMovements.filter { it.type == "funding" }.mapNotNull { it.date }.minByOrNull { it.time } ?: closedAt
                            val periodId = UUID.randomUUID().toString()
                            val batch = db.batch()
                            if (settlementAmount > 0.009) {
                                val returnData = hashMapOf<String, Any>(
                                    "type" to "return", "employeeName" to canonicalEmployee,
                                    "amount" to settlementAmount, "currency" to "EGP", "createdBy" to createdBy,
                                    "createdAt" to FieldValue.serverTimestamp(), "createdAtLocal" to closedAt,
                                    "status" to "active", "notes" to if (employeeIsOwed) "تصفية نهائية - صرف مستحقات الموظف" else "تصفية نهائية - رد باقي العهدة",
                                    "settlementFinal" to true,
                                    "settlementDirection" to if (employeeIsOwed) "factory_pays_employee" else "employee_pays_factory",
                                    "periodId" to periodId
                                )
                                batch.set(db.collection("custody_transactions").document(UUID.randomUUID().toString()), returnData)
                            }
                            val periodData = hashMapOf<String, Any>(
                                "employeeName" to canonicalEmployee,
                                "title" to "عهدة " + SimpleDateFormat("dd/MM/yyyy", Locale.US).format(startAt),
                                "startAt" to startAt,
                                "closedAt" to FieldValue.serverTimestamp(),
                                "closedAtLocal" to closedAt,
                                "funding" to funding,
                                "expenses" to totalExpenses,
                                "remaining" to remaining,
                                "settlementAmount" to settlementAmount,
                                "createdBy" to createdBy,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                            batch.set(db.collection("custody_periods").document(periodId), periodData)
                            batch.commit()
                                .addOnSuccessListener {
                                    saving = false
                                    settlementCompleted = true
                                    message = "تم إغلاق العهدة وحفظها في سجل العهد المغلقة"
                                    playSalamaSuccessSound()
                                }.addOnFailureListener { ex ->
                                    saving = false
                                    message = "تعذر تسجيل التصفية: " + (ex.localizedMessage ?: "راجع الاتصال")
                                }
                        }
                    }
                ) { Text(if (saving) "جارٍ الحفظ..." else "تأكيد التصفية", color = MgGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmSettlement = false }, enabled = !saving) {
                    Text("مراجعة", color = MgMuted)
                }
            },
            containerColor = Color.White
        )
    }
}

@Composable
private fun SummaryLine(label: String, value: Double, emphasize: Boolean = false) {
    val valueColor = when {
        !emphasize -> MgDark
        value < -0.009 -> Color(0xFFB42318)
        else -> Color(0xFF16804A)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MgDark, fontSize = 16.sp, fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium)
            Text(mgMoney(value) + " جنيه", color = valueColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Divider(color = Color(0xFFE2E7E4), thickness = 1.dp)
    }
}

@Composable
internal fun ActivityNotificationsScreen(allowedEmployees: List<String>?, onBack: () -> Unit) {
    var expenses by remember { mutableStateOf<List<ManagedExpense>>(emptyList()) }
    var movements by remember { mutableStateOf<List<ManagedMovement>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(allowedEmployees) {
        val db = FirebaseFirestore.getInstance()
        val a = db.collection("expenses").addSnapshotListener { snap, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل المصروفات"; loading = false }
            else if (snap != null) {
                expenses = snap.documents.filter { it.getString("status") == "active" &&
                    !isWorkerAdvanceExpense(it.getString("expenseType"), it.getString("category"), it.getString("description")) &&
                    (allowedEmployees == null || it.getString("employeeName") in allowedEmployees) }
                    .map { d -> ManagedExpense(d.id, d.getString("employeeName").orEmpty(),
                        d.getString("recordedBy") ?: d.getString("employeeName").orEmpty(),
                        d.getString("description").orEmpty(), (d.get("amount") as? Number)?.toDouble() ?: 0.0,
                        d.getString("category").orEmpty(), d.getBoolean("needsManagerReview") == true, mgDate(d)) }
                loading = false
            }
        }
        val b = db.collection("custody_transactions").addSnapshotListener { snap, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل الحركات"; loading = false }
            else if (snap != null) {
                movements = snap.documents.filter { it.getString("status") == "active" &&
                    (allowedEmployees == null || it.getString("employeeName") in allowedEmployees) }
                    .map { d -> ManagedMovement(d.id, d.getString("employeeName").orEmpty(), d.getString("type").orEmpty(),
                        (d.get("amount") as? Number)?.toDouble() ?: 0.0, d.getString("notes").orEmpty(),
                        d.getString("expenseId"), d.getString("settlementDirection"), mgDate(d)) }
                loading = false
            }
        }
        onDispose { a.remove(); b.remove() }
    }
    val activity = (expenses.map { Triple(it.date ?: Date(0), "مصروف " + it.employee, it.description + " — " + mgMoney(it.amount) + " جنيه") } +
        movements.map { Triple(it.date ?: Date(0), mgMovementName(it.type, it.settlementDirection) + " — " + it.employee, it.notes + " " + mgMoney(it.amount) + " جنيه") })
        .sortedByDescending { it.first }.take(100)
    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().padding(15.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("رجوع", color = MgGreen) }
                Text("الإشعارات وسجل الحركة", color = MgDark, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text("آخر 100 حركة مسجلة في قاعدة البيانات", color = MgMuted, fontSize = 11.sp)
            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MgGreen) }
                error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("تعذر التحميل: " + error, color = Color(0xFFB45309)) }
                activity.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("لا توجد حركات مسجلة", color = MgMuted) }
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(activity) { item ->
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(item.second, color = MgGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(item.third, color = MgDark, fontSize = 13.sp)
                                Text(mgDateLabel(item.first), color = MgMuted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RoleAndAppInfoScreen(accountName: String, roleTitle: String, onBack: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            TextButton(onClick = onBack) { Text("رجوع", color = MgGreen) }
            Text("معلومات الحساب والتطبيق", color = MgDark, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(14.dp))
            InfoLine("المستخدم الحالي", accountName)
            InfoLine("الدور", roleTitle)
            InfoLine("النظام", "تطبيق العهدة المالية - مصنع السلامة")
            InfoLine("المزامنة", "الحركات تتحدث مباشرة من قاعدة البيانات")
            Spacer(Modifier.height(12.dp))
            Text("سجل المصروفات والتمويلات لا يُحذف. أي رد مبلغ أو تصفية يُسجل كحركة جديدة مع الاحتفاظ بالحركات السابقة.",
                color = MgMuted, fontSize = 13.sp, lineHeight = 21.sp)
            Text("إدارة أكواد الدخول والصلاحيات تظل كما هي ولا يتم تغييرها من هذه الشاشة.",
                color = MgMuted, fontSize = 13.sp, lineHeight = 21.sp)
        }
    }
}
@Composable
private fun InfoLine(label: String, value: String) {
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(13.dp)) {
            Text(label, color = MgMuted, fontSize = 11.sp)
            Text(value, color = MgDark, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}


@Composable
internal fun AdminToolsScreen(
    onReports: () -> Unit,
    onReview: () -> Unit,
    onNotifications: () -> Unit,
    onAppInfo: () -> Unit,
    onBack: () -> Unit,
    showReview: Boolean = true
) {
    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
            TextButton(onClick = onBack) { Text("رجوع", color = MgGreen) }
            Text("إدارة النظام", color = MgDark, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("التقارير والمراجعة ومتابعة الحركات", color = MgMuted, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            AdminToolRow("التقارير المالية", "بحث وتصفية وتصدير PDF وExcel", onReports)
            if (showReview) AdminToolRow("مراجعة المصروفات غير المصنفة", "عرض القيود التي تحتاج مراجعة", onReview)
            AdminToolRow("الإشعارات وسجل الحركة", "آخر المصروفات والتمويلات والتسويات", onNotifications)
            AdminToolRow("معلومات التطبيق", "بيانات الحساب وآلية حفظ السجل", onAppInfo)
        }
    }
}

@Composable
private fun AdminToolRow(title: String, subtitle: String, action: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(bottom = 9.dp), colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().clickable(onClick = action).padding(15.dp)) {
            Text(title, color = MgDark, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(subtitle, color = MgMuted, fontSize = 11.sp)
        }
    }
}

@Composable
internal fun EmployeeDirectoryScreen(onBack: () -> Unit) {
    val people = listOf(
        "عمرو سامي" to "مدير التطبيق — جميع العهد والمصروفات وإدارة النظام",
        "عبدالله" to "مسؤول العمليات — تسجيل المصروفات ومتابعة جميع العهد",
        "أحمد حمدي" to "موظف — تسجيل ومتابعة مصروفاته الشخصية",
        "سامي هنداوي" to "الإدارة المالية — تمويل العهد والتسويات والتقارير",
        "أحمد حسن" to "مستفيد مالي — تُسجل مصروفاته بواسطة عمرو أو عبدالله"
    )
    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
            TextButton(onClick = onBack) { Text("رجوع", color = MgGreen) }
            Text("دليل المستخدمين والأدوار", color = MgDark, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            Text("عرض فقط — لم يتم تغيير أكواد الدخول أو الصلاحيات", color = MgMuted, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            people.forEach { person ->
                Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(person.first, color = MgDark, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(person.second, color = MgMuted, fontSize = 12.sp, lineHeight = 19.sp)
                    }
                }
            }
        }
    }
}


@Composable
internal fun ClosedCustodyPeriodsScreen(employee: String, onBack: () -> Unit) {
    val aliases = if (employee == "عمرو") listOf("عمرو", "عمرو سامي") else listOf(employee)
    var periods by remember(employee) { mutableStateOf<List<ClosedCustodyPeriod>>(emptyList()) }
    var loading by remember(employee) { mutableStateOf(true) }
    var selected by remember(employee) { mutableStateOf<ClosedCustodyPeriod?>(null) }
    var detailLines by remember(employee) { mutableStateOf<List<String>>(emptyList()) }
    var detailLoading by remember(employee) { mutableStateOf(false) }

    androidx.activity.compose.BackHandler {
        if (selected != null) {
            selected = null
            detailLines = emptyList()
        } else {
            onBack()
        }
    }

    DisposableEffect(employee) {
        val registration = FirebaseFirestore.getInstance().collection("custody_periods")
            .addSnapshotListener { snapshot, error ->
                if (error == null && snapshot != null) {
                    periods = snapshot.documents.filter { it.getString("employeeName") in aliases }
                        .map { d -> ClosedCustodyPeriod(
                            d.id, employee, periodDate(d, "startAt"),
                            periodDate(d, "closedAtLocal") ?: periodDate(d, "closedAt"),
                            (d.get("funding") as? Number)?.toDouble() ?: 0.0,
                            (d.get("expenses") as? Number)?.toDouble() ?: 0.0,
                            (d.get("remaining") as? Number)?.toDouble() ?: 0.0
                        ) }.sortedByDescending { it.startAt ?: Date(0) }
                }
                loading = false
            }
        onDispose { registration.remove() }
    }

    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            TextButton(onClick = { if (selected != null) { selected = null; detailLines = emptyList() } else onBack() }) {
                Text("رجوع", color = MgGreen, fontWeight = FontWeight.Bold)
            }
            Text(if (selected == null) "العهد المغلقة — $employee" else
                "تفاصيل عهدة " + (selected?.startAt?.let { SimpleDateFormat("dd/MM/yyyy", Locale.US).format(it) } ?: "سابقة"),
                color = MgDark, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(12.dp))
            if (selected == null) {
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MgGreen) }
                    periods.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("لا توجد عهد مغلقة حتى الآن", color = MgMuted)
                    }
                    else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        items(periods, key = { it.id }) { period ->
                            Card(Modifier.fillMaxWidth().clickable {
                                selected = period
                                detailLoading = true
                                detailLines = emptyList()
                                val start = period.startAt ?: Date(0)
                                val end = period.closedAt ?: Date()
                                val db = FirebaseFirestore.getInstance()
                                db.collection("expenses").get().addOnSuccessListener { expenseSnap ->
                                    val expenseLines = expenseSnap.documents.filter { d ->
                                        d.getString("employeeName") in aliases &&
                                            !isWorkerAdvanceExpense(d.getString("expenseType"), d.getString("category"), d.getString("description")) &&
                                            mgDate(d)?.let { !it.before(start) && !it.after(end) } == true
                                    }.map { d ->
                                        "مصروف: " + d.getString("description").orEmpty() + " — " +
                                            mgMoney((d.get("amount") as? Number)?.toDouble() ?: 0.0) + " جنيه"
                                    }
                                    db.collection("custody_transactions").get().addOnSuccessListener { movementSnap ->
                                        val movementLines = movementSnap.documents.filter { d ->
                                            d.getString("employeeName") in aliases &&
                                                d.getString("type") != "expense" &&
                                                mgDate(d)?.let { !it.before(start) && !it.after(end) } == true
                                        }.map { d ->
                                            mgMovementName(d.getString("type").orEmpty(), d.getString("settlementDirection")) +
                                                ": " + mgMoney((d.get("amount") as? Number)?.toDouble() ?: 0.0) + " جنيه"
                                        }
                                        detailLines = movementLines + expenseLines
                                        detailLoading = false
                                    }.addOnFailureListener { detailLoading = false }
                                }.addOnFailureListener { detailLoading = false }
                            }, colors = CardDefaults.cardColors(containerColor = Color.White)) {
                                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                    Text("عهدة " + (period.startAt?.let { SimpleDateFormat("dd/MM/yyyy", Locale.US).format(it) } ?: "بدون تاريخ"),
                                        color = MgDark, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                    Text("تاريخ التصفية: " + (period.closedAt?.let { SimpleDateFormat("dd/MM/yyyy", Locale.US).format(it) } ?: "—"),
                                        color = MgMuted, fontSize = 12.sp)
                                    Spacer(Modifier.height(6.dp))
                                    Text("التمويل: " + mgMoney(period.funding) + " جنيه   •   المصروفات: " + mgMoney(period.expenses) + " جنيه",
                                        color = MgGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("الرصيد عند التصفية: " + mgMoney(period.remaining) + " جنيه",
                                        color = MgMuted, fontSize = 12.sp)
                                    Text("اضغط لعرض التفاصيل", color = MgGreen, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            } else {
                val period = selected!!
                Text("تمويل: " + mgMoney(period.funding) + " جنيه", color = MgGreen, fontWeight = FontWeight.Bold)
                Text("مصروفات: " + mgMoney(period.expenses) + " جنيه", color = MgGreen, fontWeight = FontWeight.Bold)
                Text("تاريخ الإغلاق: " + (period.closedAt?.let { SimpleDateFormat("dd/MM/yyyy", Locale.US).format(it) } ?: "—"),
                    color = MgMuted, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                if (detailLoading) CircularProgressIndicator(color = MgGreen)
                else if (detailLines.isEmpty()) Text("لا توجد تفاصيل مسجلة لهذه العهدة", color = MgMuted)
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(detailLines) { line ->
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Text(line, Modifier.fillMaxWidth().padding(12.dp), color = MgDark, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

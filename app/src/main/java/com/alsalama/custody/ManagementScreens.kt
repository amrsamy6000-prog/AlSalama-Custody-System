package com.alsalama.custody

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
    val amount: Double, val category: String, val review: Boolean, val date: Date?
)
private data class ManagedMovement(
    val id: String, val employee: String, val type: String, val amount: Double,
    val notes: String, val expenseId: String?, val settlementDirection: String?, val date: Date?
)
private fun mgDate(d: DocumentSnapshot): Date? =
    (d.getTimestamp("createdAt") ?: d.getTimestamp("createdAtLocal"))?.toDate()
        ?: (d.get("createdAtLocal") as? Date)
private fun mgMoney(v: Double) = BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
private fun mgDateLabel(d: Date?) = d?.let { SimpleDateFormat("yyyy/MM/dd - hh:mm a", Locale.US).format(it) } ?: "—"
private fun mgMovementName(t: String, direction: String? = null) = when {
    t == "return" && direction == "factory_pays_employee" -> "صرف مستحقات موظف"
    t == "funding" -> "تمويل عهدة"
    t == "expense" -> "مصروف"
    t == "return" -> "رد مبلغ / تصفية"
    else -> "حركة مالية"
}

@Composable
internal fun ManagedExpensesScreen(title: String, allowedEmployees: List<String>?, reviewOnly: Boolean, onBack: () -> Unit) {
    var expenses by remember { mutableStateOf<List<ManagedExpense>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var onlyReview by remember { mutableStateOf(reviewOnly) }
    var employee by remember { mutableStateOf("الكل") }
    DisposableEffect(allowedEmployees) {
        val listener = FirebaseFirestore.getInstance().collection("expenses").addSnapshotListener { snap, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل المصروفات"; loading = false }
            else if (snap != null) {
                expenses = snap.documents.filter { it.getString("status") == "active" &&
                    (allowedEmployees == null || it.getString("employeeName") in allowedEmployees) }
                    .map { d -> ManagedExpense(d.id, d.getString("employeeName").orEmpty(),
                        d.getString("recordedBy") ?: d.getString("createdBy") ?: d.getString("employeeName").orEmpty(),
                        d.getString("description").orEmpty(), (d.get("amount") as? Number)?.toDouble() ?: 0.0,
                        d.getString("category").orEmpty().ifBlank { "أخرى" },
                        d.getBoolean("needsManagerReview") == true || d.getString("reviewStatus") == "pending", mgDate(d)) }
                    .sortedByDescending { it.date ?: Date(0) }
                loading = false; error = null
            }
        }
        onDispose { listener.remove() }
    }
    val employees = listOf("الكل") + expenses.map { it.employee }.distinct().sorted()
    val result = expenses.filter { item ->
        (employee == "الكل" || item.employee == employee) && (!onlyReview || item.review) &&
            listOf(item.employee, item.recorder, item.description, item.category, mgMoney(item.amount))
                .joinToString(" ").contains(search.trim(), true)
    }
    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().padding(15.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("رجوع", color = MgGreen) }
                Text(title, color = MgDark, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            }
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("بحث بالموظف أو البيان أو المبلغ") })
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
                                Text("سجله: " + item.recorder + "  •  " + mgDateLabel(item.date), color = MgMuted, fontSize = 10.sp)
                            }
                        }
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
    var loading by remember(employee) { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var settlementCompleted by remember(employee) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf("تصفية عهدة نهائية") }
    var message by remember { mutableStateOf<String?>(null) }
    DisposableEffect(employee) {
        val db = FirebaseFirestore.getInstance()
        val a = db.collection("expenses").addSnapshotListener { snap, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل المصروفات"; loading = false }
            else if (snap != null) {
                expenses = snap.documents.filter { it.getString("employeeName") in employeeAliases && it.getString("status") == "active" }
                    .map { d -> ManagedExpense(d.id, employee, "", d.getString("description").orEmpty(),
                        (d.get("amount") as? Number)?.toDouble() ?: 0.0, d.getString("category").orEmpty(),
                        d.getBoolean("needsManagerReview") == true, mgDate(d)) }
                loading = false
            }
        }
        val b = db.collection("custody_transactions").addSnapshotListener { snap, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل الحركات"; loading = false }
            else if (snap != null) {
                movements = snap.documents.filter { it.getString("employeeName") in employeeAliases && it.getString("status") == "active" }
                    .map { d -> ManagedMovement(d.id, employee, d.getString("type").orEmpty(),
                        (d.get("amount") as? Number)?.toDouble() ?: 0.0, d.getString("notes").orEmpty(),
                        d.getString("expenseId"), d.getString("settlementDirection"), mgDate(d)) }
                loading = false
            }
        }
        onDispose { a.remove(); b.remove() }
    }
    val linkedIds = movements.filter { it.type == "expense" }.mapNotNull { it.expenseId }.toSet()
    val funding = movements.filter { it.type == "funding" }.sumOf { it.amount }
    val returned = movements.filter { it.type == "return" && it.settlementDirection != "factory_pays_employee" }.sumOf { it.amount }
    val reimbursements = movements.filter { it.type == "return" && it.settlementDirection == "factory_pays_employee" }.sumOf { it.amount }
    val ledgerExpense = movements.filter { it.type == "expense" }.sumOf { it.amount }
    val totalExpenses = ledgerExpense + expenses.filter { it.id !in linkedIds }.sumOf { it.amount }
    // A positive balance is money owed back to the factory; a negative balance is owed to the employee.
    val remaining = funding - totalExpenses - returned + reimbursements
    val settlementAmount = kotlin.math.abs(remaining)
    val hasSettlement = settlementAmount > 0.009 && !settlementCompleted
    val employeeIsOwed = remaining < -0.009

    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
            TextButton(onClick = onBack) { Text("رجوع", color = MgGreen, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            Text("تصفية عهدة $employee", color = MgDark, fontSize = 29.sp, fontWeight = FontWeight.ExtraBold)
            Text("مراجعة الحساب وتحديد المبلغ النهائي المستحق", color = MgMuted, fontSize = 16.sp)
            Spacer(Modifier.height(20.dp))
            if (loading) {
                Box(Modifier.fillMaxWidth().height(130.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MgGreen) }
            } else {
                SummaryLine("إجمالي التمويل", funding)
                SummaryLine("إجمالي المصروفات", totalExpenses)
                SummaryLine("الرصيد المتبقي", remaining, true)
                Spacer(Modifier.height(10.dp))
                if (hasSettlement) {
                    Card(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (employeeIsOwed) Color(0xFFFFE9E7) else Color(0xFFE4F3E9)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (employeeIsOwed) "💵  مستحقات الموظف لدى المصنع" else "💰  مبلغ مستحق للمصنع",
                                color = if (employeeIsOwed) Color(0xFFB42318) else Color(0xFF176B45),
                                fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                if (employeeIsOwed) "$employee ليه عندك" else "كده ليك عند $employee",
                                color = MgDark, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(mgMoney(settlementAmount) + " جنيه",
                                color = if (employeeIsOwed) Color(0xFFB42318) else Color(0xFF176B45),
                                fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (employeeIsOwed) "الموظف دفع من جيبه أكثر من قيمة العهدة، والمصنع يسدد له هذا المبلغ عند التصفية."
                                else "المبلغ المتبقي من العهدة مع الموظف، ويتم توريده للمصنع عند التصفية.",
                                color = MgDark, fontSize = 15.sp, lineHeight = 23.sp, textAlign = TextAlign.Center
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        notes, { notes = it; message = null }, Modifier.fillMaxWidth().heightIn(min = 62.dp),
                        label = { Text("ملاحظات التصفية (اختياري)", fontSize = 15.sp) },
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            if (!saving && hasSettlement) {
                                saving = true
                                val transactionType = "return"
                                val settlementNote = if (employeeIsOwed)
                                    "تصفية نهائية - صرف مستحقات الموظف" else "تصفية نهائية - رد باقي العهدة"
                                val data = hashMapOf<String, Any>(
                                    "type" to transactionType,
                                    "employeeName" to canonicalEmployee,
                                    "amount" to settlementAmount,
                                    "currency" to "EGP",
                                    "createdBy" to createdBy,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "createdAtLocal" to Date(),
                                    "status" to "active",
                                    "notes" to listOf(settlementNote, notes.trim()).filter { it.isNotBlank() }.joinToString(" - "),
                                    "settlementFinal" to true,
                                    "settlementDirection" to if (employeeIsOwed) "factory_pays_employee" else "employee_pays_factory"
                                )
                                FirebaseFirestore.getInstance().collection("custody_transactions")
                                    .document(UUID.randomUUID().toString()).set(data)
                                    .addOnSuccessListener {
                                        saving = false
                                        settlementCompleted = true
                                        message = if (employeeIsOwed)
                                            "تم تسجيل صرف مستحقات $employee وإتمام التصفية."
                                        else "تم تسجيل استرداد المبلغ من $employee وإتمام التصفية."
                                    }.addOnFailureListener { ex ->
                                        saving = false
                                        message = "تعذر تسجيل التصفية: " + (ex.localizedMessage ?: "راجع الاتصال")
                                    }
                            }
                        },
                        enabled = !saving && hasSettlement,
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                        shape = RoundedCornerShape(17.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = if (employeeIsOwed) Color(0xFFB42318) else MgGreen)
                    ) {
                        Text(
                            if (saving) "جارٍ تسجيل التصفية..." else if (employeeIsOwed)
                                "تأكيد صرف مستحقات الموظف وإغلاق العهدة"
                            else "تأكيد استرداد المبلغ وإغلاق العهدة",
                            fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
                        )
                    }
                } else {
                    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFE4F3E9)),
                        shape = RoundedCornerShape(18.dp)) {
                        Text("العهدة متصفية حسابيًا بالفعل، ولا يوجد مبلغ مستحق لأي طرف.",
                            Modifier.fillMaxWidth().padding(22.dp), color = Color(0xFF176B45),
                            fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 28.sp)
                    }
                }
                if (message != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(message.orEmpty(), color = MgGreen, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (error != null) Text("تنبيه: " + error, color = Color(0xFFB45309), fontSize = 14.sp)
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: Double, emphasize: Boolean = false) {
    val valueColor = when {
        !emphasize -> MgDark
        value < -0.009 -> Color(0xFFB42318)
        else -> Color(0xFF16804A)
    }
    val background = when {
        !emphasize -> Color.White
        value < -0.009 -> Color(0xFFFFE9E7)
        else -> Color(0xFFE4F3E9)
    }
    Card(Modifier.fillMaxWidth().padding(bottom = 10.dp), shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = background),
        elevation = CardDefaults.cardElevation(defaultElevation = if (emphasize) 2.dp else 1.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 19.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MgDark, fontSize = 18.sp, fontWeight = if (emphasize) FontWeight.ExtraBold else FontWeight.Bold)
            Text(mgMoney(value) + " جنيه", color = valueColor, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
        }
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
    onBack: () -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
            TextButton(onClick = onBack) { Text("رجوع", color = MgGreen) }
            Text("إدارة النظام", color = MgDark, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("التقارير والمراجعة ومتابعة الحركات", color = MgMuted, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            AdminToolRow("التقارير المالية", "بحث وتصفية وتصدير PDF وExcel", onReports)
            AdminToolRow("مراجعة المصروفات غير المصنفة", "عرض القيود التي تحتاج مراجعة", onReview)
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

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
    val notes: String, val expenseId: String?, val date: Date?
)
private fun mgDate(d: DocumentSnapshot): Date? =
    (d.getTimestamp("createdAt") ?: d.getTimestamp("createdAtLocal"))?.toDate()
        ?: (d.get("createdAtLocal") as? Date)
private fun mgMoney(v: Double) = BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
private fun mgDateLabel(d: Date?) = d?.let { SimpleDateFormat("yyyy/MM/dd - hh:mm a", Locale.US).format(it) } ?: "—"
private fun mgMovementName(t: String) = when(t) {
    "funding" -> "تمويل عهدة"
    "expense" -> "مصروف"
    "return" -> "رد مبلغ / تصفية"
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
    var error by remember { mutableStateOf<String?>(null) }
    var amountText by remember { mutableStateOf("") }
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
                        d.getString("expenseId"), mgDate(d)) }
                loading = false
            }
        }
        onDispose { a.remove(); b.remove() }
    }
    val linkedIds = movements.filter { it.type == "expense" }.mapNotNull { it.expenseId }.toSet()
    val funding = movements.filter { it.type == "funding" }.sumOf { it.amount }
    val returned = movements.filter { it.type == "return" }.sumOf { it.amount }
    val ledgerExpense = movements.filter { it.type == "expense" }.sumOf { it.amount }
    val totalExpenses = ledgerExpense + expenses.filter { it.id !in linkedIds }.sumOf { it.amount }
    val remaining = funding - totalExpenses - returned
    val entered = amountText.trim().replace(',', '.').toDoubleOrNull()
    LaunchedEffect(remaining, loading) { if (!loading && amountText.isBlank() && remaining > 0.0) amountText = mgMoney(remaining) }
    Surface(Modifier.fillMaxSize(), color = MgBg) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
            TextButton(onClick = onBack) { Text("رجوع", color = MgGreen) }
            Text("تصفية عهدة " + employee, color = MgDark, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("مراجعة التمويل والمصروفات والرصيد قبل تسجيل رد المبلغ", color = MgMuted, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            if (loading) Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MgGreen) }
            else {
                SummaryLine("إجمالي التمويل", funding)
                SummaryLine("إجمالي المصروفات", totalExpenses)
                SummaryLine("المبالغ المرتدة سابقًا", returned)
                SummaryLine("الرصيد المتبقي", remaining, true)
                when {
                    remaining < -0.009 -> Text("يوجد عجز بقيمة " + mgMoney(-remaining) + " جنيه. راجع الحركات قبل التصفية.", color = Color(0xFFB42318), fontWeight = FontWeight.Bold)
                    remaining <= 0.009 -> Text("الرصيد صفر؛ العهدة متصفية حسابيًا بالفعل.", color = MgGreen, fontWeight = FontWeight.Bold)
                    else -> {
                        OutlinedTextField(amountText, { amountText = it; message = null }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("المبلغ المرتد بالجنيه") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("بيان التصفية") })
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = {
                            val value = entered
                            if (value == null || value <= 0.0) message = "اكتب مبلغًا صحيحًا أكبر من صفر."
                            else if (value > remaining + 0.009) message = "المبلغ أكبر من الرصيد المتبقي."
                            else {
                                saving = true
                                val finalSettlement = kotlin.math.abs(value - remaining) <= 0.009
                                val data = hashMapOf<String, Any>(
                                    "type" to "return", "employeeName" to canonicalEmployee, "amount" to value,
                                    "currency" to "EGP", "createdBy" to createdBy,
                                    "createdAt" to FieldValue.serverTimestamp(), "createdAtLocal" to Date(),
                                    "status" to "active", "notes" to notes.trim(), "settlementFinal" to finalSettlement
                                )
                                FirebaseFirestore.getInstance().collection("custody_transactions")
                                    .document(UUID.randomUUID().toString()).set(data)
                                    .addOnSuccessListener {
                                        saving = false; amountText = ""
                                        message = if (finalSettlement) "تم تسجيل رد الرصيد وإتمام التصفية الحسابية." else "تم تسجيل رد جزء من المبلغ."
                                    }.addOnFailureListener { ex ->
                                        saving = false; message = "تعذر تسجيل التصفية: " + (ex.localizedMessage ?: "راجع الاتصال")
                                    }
                            }
                        }, enabled = !saving && entered != null && entered > 0.0 && entered <= remaining + 0.009,
                            modifier = Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = MgGreen)) {
                            Text(if (saving) "جارٍ التسجيل..." else "تأكيد رد المبلغ والتصفية", fontWeight = FontWeight.Bold)
                        }
                        if (message != null) Text(message.orEmpty(), color = MgGreen, fontSize = 12.sp)
                    }
                }
            }
            if (error != null) Text("تنبيه: " + error, color = Color(0xFFB45309), fontSize = 12.sp)
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: Double, emphasize: Boolean = false) {
    Card(Modifier.fillMaxWidth().padding(bottom = 7.dp), colors = CardDefaults.cardColors(containerColor = if (emphasize) Color(0xFFE5F1E9) else Color.White)) {
        Row(Modifier.fillMaxWidth().padding(13.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = MgDark, fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Normal)
            Text(mgMoney(value) + " جنيه", color = if (emphasize) MgGreen else MgDark, fontWeight = FontWeight.ExtraBold)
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
                        d.getString("expenseId"), mgDate(d)) }
                loading = false
            }
        }
        onDispose { a.remove(); b.remove() }
    }
    val activity = (expenses.map { Triple(it.date ?: Date(0), "مصروف " + it.employee, it.description + " — " + mgMoney(it.amount) + " جنيه") } +
        movements.map { Triple(it.date ?: Date(0), mgMovementName(it.type) + " — " + it.employee, it.notes + " " + mgMoney(it.amount) + " جنيه") })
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

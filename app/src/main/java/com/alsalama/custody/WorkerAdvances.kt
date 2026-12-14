package com.alsalama.custody

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.DocumentSnapshot
import java.util.TimeZone
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val AdvGreen=Color(0xFF176B55)
private val AdvDark=Color(0xFF153F35)
private val AdvGold=Color(0xFF9A6A18)
private val AdvBg=Color(0xFFF2F6F4)
private fun advMonth(date: Date = Date()) = SimpleDateFormat("yyyy-MM", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("Africa/Cairo")
}.format(date)
private fun isCurrentAdvMonth(date: Date?, monthKey: String?): Boolean =
    if (date != null) advMonth(date) == advMonth() else monthKey == advMonth()
private fun legacyAdvanceWorker(doc: DocumentSnapshot): String? {
    doc.getString("advanceWorkerName")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    val description = doc.getString("description").orEmpty()
    val marker = description.indexOf("سلفة عامل")
    if (marker < 0) return null
    return description.substring(marker + "سلفة عامل".length)
        .trim().removePrefix(":").removePrefix("：").trim()
        .substringBefore(" - ").trim().takeIf { it.isNotEmpty() }
}
private fun advMonthName()=SimpleDateFormat("MMMM",Locale("ar","EG")).format(Date())
private fun advMoney(v: Double): String {
    val symbols = java.text.DecimalFormatSymbols(Locale.US).apply {
        groupingSeparator = ','
        decimalSeparator = '.'
        zeroDigit = '٠'
    }
    return java.text.DecimalFormat("#,##0.##", symbols).format(v)
}
private fun normalizeAdvAmount(input: String): String {
    val mapped = input.map { ch ->
        when (ch) {
            in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
            in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
            '٫', '،', ',' -> '.'
            else -> ch
        }
    }.filter { it.isDigit() || it == '.' }.joinToString("")
    val decimalIndex = mapped.indexOf('.')
    return if (decimalIndex < 0) mapped else mapped.take(decimalIndex + 1) +
        mapped.drop(decimalIndex + 1).filter { it != '.' }
}
private data class AdvRow(val id: String, val worker: String, val holder: String, val amount: Double, val isLegacy: Boolean = false, val linkedExpenseId: String? = null, val date: Date? = null)

@Composable
internal fun WorkerAdvanceEntryScreen(custodyHolder: String, createdBy: String, onBack: () -> Unit, onSaved: () -> Unit) {
    var worker by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var workers by remember { mutableStateOf(listOf("حلاوة", "ياسين", "عبده ياسر")) }
    var showAddWorker by remember { mutableStateOf(false) }
    var newWorkerName by remember { mutableStateOf("") }
    var addingWorker by remember { mutableStateOf(false) }
    val value = amount.trim().toDoubleOrNull()

    DisposableEffect(Unit) {
        val registration = FirebaseFirestore.getInstance()
            .collection("worker_advance_workers")
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null) {
                    val savedNames = snapshot.documents
                        .mapNotNull { it.getString("workerName")?.trim()?.takeIf(String::isNotEmpty) }
                    workers = (listOf("حلاوة", "ياسين", "عبده ياسر") + savedNames)
                        .distinctBy { it.lowercase(Locale.ROOT) }
                }
            }
        onDispose { registration.remove() }
    }

    Surface(Modifier.fillMaxSize(), color = AdvBg) {
        Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
            TextButton(onClick = onBack) { Text("رجوع", color = AdvGreen) }
            Text("تسجيل سلفة عامل", color = AdvDark, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
            Text("السلفة تُسجل في كشف سلف العمال فقط، ولا تدخل في عهدة الموظف أو مصروفاته", color = Color.Gray, fontSize = 13.sp)
            Spacer(Modifier.height(18.dp))
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("اسم العامل", color = AdvDark, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    Spacer(Modifier.height(10.dp))
                    workers.forEach { name ->
                        Card(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp).height(50.dp).clickable { worker = name },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = if (worker == name) Color(0xFFE7F0EB) else Color(0xFFF7F9F7)),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Row(
                                Modifier.fillMaxSize().padding(horizontal = 15.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (worker == name) "●" else "○", color = AdvGreen, fontSize = 18.sp)
                                Spacer(Modifier.width(11.dp))
                                Text(name, color = AdvDark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(
                            onClick = { newWorkerName = ""; showAddWorker = true },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            Text("+", color = AdvGreen, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                            Spacer(Modifier.width(6.dp))
                            Text("إضافة عامل جديد", color = AdvGreen, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("مبلغ السلفة بالجنيه", color = AdvDark, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { input ->
                            amount = normalizeAdvAmount(input)
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("اكتب المبلغ") },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
                            color = AdvDark, textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            }
            if (error != null) Text(error.orEmpty(), color = Color.Red)
            Button(
                onClick = {
                    if (worker.isBlank() || value == null || value <= 0) {
                        error = "اختار العامل واكتب مبلغ صحيح."
                    } else {
                        saving = true
                        val db = FirebaseFirestore.getInstance()
                        val advance = hashMapOf<String, Any>(
                            "workerName" to worker, "custodyHolder" to custodyHolder,
                            "amount" to value, "createdBy" to createdBy,
                            "monthKey" to advMonth(), "createdAt" to FieldValue.serverTimestamp(),
                            "createdAtLocal" to Date(), "status" to "active", "cleared" to false
                        )
                        db.collection("worker_advances").document(UUID.randomUUID().toString()).set(advance)
                            .addOnSuccessListener { saving = false; onSaved() }
                            .addOnFailureListener { e ->
                                saving = false
                                error = "تعذر تسجيل السلفة [" +
                                    ((e as? FirebaseFirestoreException)?.code?.name ?: e.javaClass.simpleName) +
                                    "]: " + (e.localizedMessage ?: "حاول مرة أخرى")
                            }
                    }
                },
                enabled = !saving && worker.isNotBlank() && value != null && value > 0,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AdvGold)
            ) { Text(if (saving) "جارٍ التسجيل..." else "تسجيل السلفة", fontWeight = FontWeight.Bold) }
        }
    }

    if (showAddWorker) {
        AlertDialog(
            onDismissRequest = { if (!addingWorker) showAddWorker = false },
            title = { Text("إضافة عامل جديد", color = AdvDark, fontWeight = FontWeight.ExtraBold) },
            text = {
                OutlinedTextField(
                    value = newWorkerName,
                    onValueChange = { newWorkerName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("اسم العامل") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !addingWorker && newWorkerName.trim().isNotEmpty(),
                    onClick = {
                        val name = newWorkerName.trim()
                        if (workers.any { it.equals(name, ignoreCase = true) }) {
                            worker = workers.first { it.equals(name, ignoreCase = true) }
                            showAddWorker = false
                        } else {
                            addingWorker = true
                            val doc = FirebaseFirestore.getInstance().collection("worker_advance_workers")
                                .document(UUID.randomUUID().toString())
                            doc.set(mapOf(
                                "workerName" to name,
                                "createdBy" to createdBy,
                                "createdAt" to FieldValue.serverTimestamp()
                            ))
                                .addOnSuccessListener {
                                    workers = workers + name
                                    worker = name
                                    addingWorker = false
                                    showAddWorker = false
                                }
                                .addOnFailureListener { e ->
                                    addingWorker = false
                                    error = "تعذر إضافة اسم العامل: " + (e.localizedMessage ?: "حاول مرة أخرى")
                                }
                        }
                    }
                ) { Text(if (addingWorker) "جارٍ الإضافة..." else "إضافة", color = AdvGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showAddWorker = false }, enabled = !addingWorker) {
                    Text("إلغاء", color = AdvGreen)
                }
            },
            containerColor = Color.White
        )
    }
}

private fun advHolderLabel(raw: String): String = when (raw.trim()) {
    "عمرو سامي", "عمرو" -> "عمرو"
    "عبدالله ممدوح", "عبدالله" -> "عبدالله"
    else -> raw.trim().ifBlank { "غير محدد" }
}

@Composable
internal fun WorkerAdvancesManagementScreen(createdBy: String, onBack: () -> Unit, canClear: Boolean = true) {
    val db = remember { FirebaseFirestore.getInstance() }
    val workers = listOf("حلاوة", "ياسين", "عبده ياسر")
    var advanceRows by remember { mutableStateOf<List<AdvRow>>(emptyList()) }
    var legacyRows by remember { mutableStateOf<List<AdvRow>>(emptyList()) }
    var archivedLegacyIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    var selectedWorker by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val advanceRegistration = db.collection("worker_advances").addSnapshotListener { snapshot, e ->
            if (e != null) {
                error = e.localizedMessage ?: "تعذر تحميل كشف السلف"
                loading = false
            } else if (snapshot != null) {
                advanceRows = snapshot.documents
                    .filter { doc ->
                        doc.getString("status") == "active" &&
                            doc.getBoolean("cleared") != true &&
                            isCurrentAdvMonth(
                                doc.getTimestamp("createdAt")?.toDate() ?: (doc.get("createdAtLocal") as? Date),
                                doc.getString("monthKey")
                            )
                    }
                    .map { doc ->
                        AdvRow(
                            doc.id,
                            doc.getString("workerName").orEmpty(),
                            doc.getString("custodyHolder") ?: doc.getString("createdBy").orEmpty(),
                            (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                            isLegacy = false,
                            linkedExpenseId = doc.getString("expenseId"),
                            date = doc.getTimestamp("createdAt")?.toDate() ?: (doc.get("createdAtLocal") as? Date)
                        )
                    }
                    .sortedBy { it.worker }
                error = null
                loading = false
            }
        }
        val legacyRegistration = db.collection("expenses").addSnapshotListener { snapshot, e ->
            if (e != null) {
                error = e.localizedMessage ?: "تعذر تحميل السلف القديمة"
            } else if (snapshot != null) {
                legacyRows = snapshot.documents.mapNotNull { doc ->
                    val description = doc.getString("description").orEmpty()
                    val isAdvance = isWorkerAdvanceExpense(
                        doc.getString("expenseType"), doc.getString("category"), description
                    )
                    val date = doc.getTimestamp("createdAt")?.toDate() ?: (doc.get("createdAtLocal") as? Date)
                    val worker = legacyAdvanceWorker(doc)
                    if (!isAdvance || doc.getString("status") != "active" ||
                        !isCurrentAdvMonth(date, doc.getString("monthKey")) || worker.isNullOrBlank()) null
                    else AdvRow(
                        doc.id, worker!!,
                        doc.getString("employeeName") ?: doc.getString("recordedBy") ?: doc.getString("createdBy").orEmpty(),
                        (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                        isLegacy = true,
                        date = date
                    )
                }
            }
        }
        val archiveRegistration = db.collection("worker_advance_archives").addSnapshotListener { snapshot, e ->
            if (e == null && snapshot != null) {
                archivedLegacyIds = snapshot.documents
                    .filter { it.getBoolean("undone") != true }
                    .flatMap { (it.get("legacyExpenseIds") as? List<*>)?.filterIsInstance<String>().orEmpty() }
                    .toSet()
            }
        }
        onDispose {
            advanceRegistration.remove()
            legacyRegistration.remove()
            archiveRegistration.remove()
        }
    }

    val linkedExpenseIds = advanceRows.mapNotNull { it.linkedExpenseId }.toSet()
    val rows = advanceRows + legacyRows.filter { it.id !in linkedExpenseIds && it.id !in archivedLegacyIds }
    val total = rows.sumOf { it.amount }
    // Show only workers who currently have an outstanding advance.
    val summaries = rows
        .map { it.worker.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .sorted()
        .map { worker ->
            val workerRows = rows.filter { it.worker.trim() == worker }
            worker to workerRows
        }
        .filter { (_, workerRows) -> workerRows.sumOf { it.amount } > 0.0 }
    val holderTotals = rows.groupBy { advHolderLabel(it.holder) }
        .mapValues { (_, entries) -> entries.sumOf { it.amount } }
    val amrTotal = holderTotals["عمرو"] ?: 0.0
    val abdullahTotal = holderTotals["عبدالله"] ?: 0.0

    fun clearAll() {
        if (!canClear || rows.isEmpty() || rows.size > 450 || busy) return
        busy = true
        val archiveId = UUID.randomUUID().toString()
        val batch = db.batch()
        val actualRows = rows.filterNot { it.isLegacy }
        val legacyIds = rows.filter { it.isLegacy }.map { it.id }
        batch.set(
            db.collection("worker_advance_archives").document(archiveId),
            mapOf(
                "advanceIds" to actualRows.map { it.id },
                "legacyExpenseIds" to legacyIds,
                "total" to total,
                "count" to rows.size,
                "createdBy" to createdBy,
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtLocal" to Date(),
                "undone" to false
            )
        )
        actualRows.forEach { row ->
            batch.update(
                db.collection("worker_advances").document(row.id),
                mapOf(
                    "cleared" to true,
                    "archiveId" to archiveId,
                    "clearedAt" to FieldValue.serverTimestamp()
                )
            )
        }
        batch.commit()
            .addOnSuccessListener {
                busy = false
                clearConfirm = false
            }
            .addOnFailureListener { e ->
                busy = false
                error = "تعذر تصفية السلف: " + (e.localizedMessage ?: "راجع الاتصال")
            }
    }

    Surface(Modifier.fillMaxSize(), color = AdvBg) {
        Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) {
                    Text("رجوع", color = AdvGreen, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
            Spacer(Modifier.height(6.dp))

            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = AdvDark),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "إجمالي السلف الحالية",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                            Text(
                                "شهر ${advMonthName()}",
                                color = Color(0xFFD7E9E0),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${advMoney(total)} جنيه",
                            modifier = Modifier.weight(1f),
                            color = Color.White,
                            fontSize = when {
                                advMoney(total).length >= 11 -> 16.sp
                                advMoney(total).length >= 9 -> 18.sp
                                else -> 21.sp
                            },
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = androidx.compose.ui.text.style.TextAlign.End
                        )
                    }
                    Spacer(Modifier.height(9.dp))
                    Row(
                        Modifier.fillMaxWidth()
                            .height(82.dp)
                            .background(Color(0xFF245B4C), RoundedCornerShape(12.dp))
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf("عمرو" to amrTotal, "عبدالله" to abdullahTotal).forEachIndexed { index, (holderName, holderAmount) ->
                            if (index > 0) {
                                Box(
                                    Modifier.width(1.dp).height(62.dp)
                                        .background(Color(0xFF8BB5A4), RoundedCornerShape(1.dp))
                                )
                            }
                            Column(
                                Modifier.weight(1f).fillMaxHeight().padding(horizontal = 3.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    holderName,
                                    color = Color.White,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1
                                )
                                Spacer(Modifier.height(3.dp))
                                val holderAmountText = "${advMoney(holderAmount)} جنيه"
                                Text(
                                    holderAmountText,
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color.White,
                                    fontSize = when {
                                        holderAmountText.length >= 14 -> 13.sp
                                        holderAmountText.length >= 12 -> 15.sp
                                        holderAmountText.length >= 10 -> 17.sp
                                        else -> 19.sp
                                    },
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier.fillMaxWidth()
                            .height(124.dp)
                            .background(Color(0xFF245B4C), RoundedCornerShape(16.dp))
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf("عمرو" to amrTotal, "عبدالله" to abdullahTotal).forEachIndexed { index, (holderName, holderAmount) ->
                            if (index > 0) {
                                Box(
                                    Modifier.width(2.dp).height(92.dp)
                                        .background(Color(0xFF8BB5A4), RoundedCornerShape(2.dp))
                                )
                            }
                            Column(
                                Modifier.weight(1f).fillMaxHeight().padding(horizontal = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    holderName,
                                    color = Color.White,
                                    fontSize = 25.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1
                                )
                                Spacer(Modifier.height(7.dp))
                                val amountText = advMoney(holderAmount)
                                Text(
                                    amountText,
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color.White,
                                    fontSize = when {
                                        amountText.length >= 12 -> 17.sp
                                        amountText.length >= 10 -> 19.sp
                                        amountText.length >= 8 -> 21.sp
                                        else -> 25.sp
                                    },
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                Text(
                                    "جنيه",
                                    color = Color(0xFFD7E9E0),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            if (error != null) {
                Spacer(Modifier.height(7.dp))
                Text(error.orEmpty(), color = Color(0xFFB42318), fontSize = 12.sp)
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (loading) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(25.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AdvGreen)
                        }
                    }
                } else {
                    items(summaries) { summary ->
                        val worker = summary.first
                        val workerRows = summary.second
                        val workerTotal = workerRows.sumOf { it.amount }
                        Card(
                            Modifier.fillMaxWidth().pointerInput(worker) {
                                detectTapGestures(onDoubleTap = { selectedWorker = worker })
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth().height(76.dp).padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(10.dp).background(Color(0xFF78A995), RoundedCornerShape(50))
                                )
                                Spacer(Modifier.width(13.dp))
                                Text(worker, color = AdvDark, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    if (workerTotal > 0.0) "${advMoney(workerTotal)} جنيه" else "لا توجد سلف",
                                    color = if (workerTotal > 0.0) AdvGreen else Color(0xFF7A8580),
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                if (canClear) {
                    // This action deliberately stays after the final worker card.
                    item {
                        Spacer(Modifier.height(2.dp))
                        Button(
                            onClick = { clearConfirm = true },
                            enabled = !loading && rows.isNotEmpty() && !busy && rows.size <= 450,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFB83232),
                                disabledContainerColor = Color(0xFFE5E7EB)
                            )
                        ) {
                            Text("✓   تصفية جميع السلف", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (selectedWorker != null) {
        val detailRows = rows.filter { it.worker == selectedWorker }
            .sortedWith(compareBy<AdvRow> { it.date ?: Date(0) }.thenBy { it.id })
        AlertDialog(
            onDismissRequest = { selectedWorker = null },
            title = {
                Text("تفاصيل سلف ${selectedWorker}", color = AdvDark, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp)
            },
            text = {
                if (detailRows.isEmpty()) {
                    Text("لا توجد سلف مسجلة لهذا العامل.", color = AdvDark)
                } else {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        detailRows.forEach { entry ->
                            val dateLabel = entry.date?.let {
                                SimpleDateFormat("d/M", Locale("ar", "EG")).format(it)
                            } ?: "تاريخ غير مسجل"
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${advMoney(entry.amount)}ج من ${advHolderLabel(entry.holder)}",
                                    color = AdvDark,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(dateLabel, color = AdvGreen, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                            HorizontalDivider(color = AdvBg)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedWorker = null }) {
                    Text("إغلاق", color = AdvGreen, fontWeight = FontWeight.Bold)
                }
            },
            containerColor = Color.White
        )
    }

    if (canClear && clearConfirm) {
        AlertDialog(
            onDismissRequest = { if (!busy) clearConfirm = false },
            title = { Text("تأكيد تصفية جميع السلف", color = AdvDark, fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "هيتم حفظ ${rows.size} سلفة بإجمالي ${advMoney(total)} جنيه في الأرشيف، من غير حذف المصروفات.",
                    color = AdvDark
                )
            },
            confirmButton = {
                TextButton(onClick = { clearAll() }, enabled = !busy) {
                    Text(if (busy) "جارٍ الحفظ..." else "تأكيد التصفية", color = Color(0xFFB83232), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { clearConfirm = false }, enabled = !busy) {
                    Text("إلغاء", color = AdvGreen)
                }
            },
            containerColor = Color.White
        )
    }
}

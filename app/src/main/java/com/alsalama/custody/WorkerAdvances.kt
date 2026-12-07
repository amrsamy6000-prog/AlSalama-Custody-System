package com.alsalama.custody

import androidx.compose.foundation.clickable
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
private fun advMoney(v:Double)=java.text.DecimalFormat("#,##0.##",java.text.DecimalFormatSymbols(Locale.US)).format(v)
private data class AdvRow(val id: String, val worker: String, val holder: String, val amount: Double, val isLegacy: Boolean = false, val linkedExpenseId: String? = null)

@Composable
internal fun WorkerAdvanceEntryScreen(custodyHolder: String, createdBy: String, onBack: () -> Unit, onSaved: () -> Unit) {
    var worker by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val value = amount.trim().replace(',', '.').toDoubleOrNull()
    val workers = listOf("حلاوة", "ياسين", "عبده ياسر")

    Surface(Modifier.fillMaxSize(), color = AdvBg) {
        Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
            TextButton(onClick = onBack) { Text("رجوع", color = AdvGreen) }
            Text("تسجيل سلفة عامل", color = AdvDark, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
            Text("السلفة تُسجل في كشف سلف العمال فقط، ولا تدخل في عهدة الموظف أو مصروفاته", color = Color.Gray, fontSize = 13.sp)
            Spacer(Modifier.height(18.dp))
            Text("اسم العامل", color = AdvDark, fontWeight = FontWeight.Bold)
            workers.forEach { name ->
                Card(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { worker = name },
                    colors = CardDefaults.cardColors(containerColor = if (worker == name) Color(0xFFFFE9C7) else Color.White)
                ) { Text(name, Modifier.fillMaxWidth().padding(12.dp), color = AdvDark) }
            }
            OutlinedTextField(
                value = amount, onValueChange = { amount = it; error = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("مبلغ السلفة بالجنيه") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
            OutlinedTextField(
                value = notes, onValueChange = { notes = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("ملاحظة (اختياري)") }, minLines = 2
            )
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
                            "amount" to value, "createdBy" to createdBy, "notes" to notes.trim(),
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
}

private fun advHolderLabel(raw: String): String = when (raw.trim()) {
    "عمرو سامي", "عمرو" -> "عمرو"
    "عبدالله ممدوح", "عبدالله" -> "عبدالله"
    else -> raw.trim().ifBlank { "غير محدد" }
}

@Composable
internal fun WorkerAdvancesManagementScreen(createdBy: String, onBack: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val workers = listOf("حلاوة", "ياسين", "عبده ياسر")
    var advanceRows by remember { mutableStateOf<List<AdvRow>>(emptyList()) }
    var legacyRows by remember { mutableStateOf<List<AdvRow>>(emptyList()) }
    var archivedLegacyIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }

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
                            linkedExpenseId = doc.getString("expenseId")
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
                        !isCurrentAdvMonth(date, doc.getString("monthKey")) || worker?.let { it in workers } != true) null
                    else AdvRow(
                        doc.id, worker!!,
                        doc.getString("employeeName") ?: doc.getString("recordedBy") ?: doc.getString("createdBy").orEmpty(),
                        (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                        isLegacy = true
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
    val summaries = workers.map { worker ->
        val workerRows = rows.filter { it.worker == worker }
        val byHolder = workerRows
            .groupBy { advHolderLabel(it.holder) }
            .map { (holder, entries) -> holder to entries.sumOf { it.amount } }
            .sortedBy { if (it.first == "عمرو") 0 else if (it.first == "عبدالله") 1 else 2 }
        Triple(worker, workerRows.sumOf { it.amount }, byHolder)
    }

    fun clearAll() {
        if (rows.isEmpty() || rows.size > 450 || busy) return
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("رجوع", color = AdvGreen, fontWeight = FontWeight.Bold) }
                Text("سلف العمال", color = AdvDark, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            }
            Spacer(Modifier.height(12.dp))

            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = AdvDark),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("إجمالي السلف الحالية – شهر ${advMonthName()}", color = Color(0xFFD8E9E1), fontSize = 14.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            advMoney(total) + " جنيه",
                            color = Color.White,
                            fontSize = 27.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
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
                verticalArrangement = Arrangement.spacedBy(9.dp)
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
                        val workerTotal = summary.second
                        val sources = summary.third
                        Card(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                        ) {
                            val displayText = if (workerTotal <= 0.0) {
                                "$worker  0"
                            } else {
                                "$worker :- " + sources.joinToString(" + ") { source ->
                                    "${advMoney(source.second)}ج من ${source.first}"
                                }
                            }
                            Text(
                                displayText,
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 15.dp),
                                color = AdvDark,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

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

    if (clearConfirm) {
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

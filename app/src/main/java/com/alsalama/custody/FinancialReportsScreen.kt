package com.alsalama.custody

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class FinancialReportRow(
    val id: String,
    val date: Date?,
    val employee: String,
    val type: String,
    val description: String,
    val category: String,
    val amount: Double
)

private val ReportGreen = Color(0xFF176B55)
private val ReportDark = Color(0xFF153F35)
private val ReportMuted = Color(0xFF718079)

private fun reportDate(document: com.google.firebase.firestore.DocumentSnapshot): Date? {
    return document.getTimestamp("createdAt")?.toDate()
        ?: (document.get("createdAtLocal") as? Timestamp)?.toDate()
        ?: (document.get("createdAtLocal") as? Date)
}

private fun reportDateText(date: Date?): String =
    date?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(it) } ?: "—"

private fun reportMoney(value: Double): String =
    java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

private fun csvCell(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""

@Composable
internal fun FinancialReportsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var rows by remember { mutableStateOf<List<FinancialReportRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var employeeFilter by remember { mutableStateOf("") }
    var fromDate by remember { mutableStateOf("") }
    var toDate by remember { mutableStateOf("") }
    var exportMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val db = FirebaseFirestore.getInstance()
        var expenseDocs: List<com.google.firebase.firestore.DocumentSnapshot> = emptyList()
        var movementDocs: List<com.google.firebase.firestore.DocumentSnapshot> = emptyList()
        fun refresh() {
            val existingExpenseIds = expenseDocs.map { it.id }.toSet()
            val expenseRows = expenseDocs.filter { it.getString("status") == "active" }.map { doc ->
                FinancialReportRow(
                    doc.id, reportDate(doc), doc.getString("employeeName").orEmpty(),
                    "مصروف", doc.getString("description").orEmpty(),
                    doc.getString("category").orEmpty(),
                    (doc.get("amount") as? Number)?.toDouble() ?: 0.0
                )
            }
            val movementRows = movementDocs.filter {
                it.getString("status") == "active" &&
                    !(it.getString("type") == "expense" && it.getString("expenseId")?.let { id -> id in existingExpenseIds } == true)
            }.mapNotNull { doc ->
                val type = when {
                    doc.getString("type") == "return" && doc.getString("settlementDirection") == "factory_pays_employee" -> "صرف مستحقات موظف"
                    doc.getString("type") == "funding" -> "تمويل عهدة"
                    doc.getString("type") == "return" -> "رد مبلغ"
                    doc.getString("type") == "settlement" -> "تسوية"
                    doc.getString("type") == "expense" -> "مصروف"
                    else -> null
                } ?: return@mapNotNull null
                FinancialReportRow(
                    doc.id, reportDate(doc), doc.getString("employeeName").orEmpty(),
                    type, doc.getString("notes").orEmpty(), "",
                    (doc.get("amount") as? Number)?.toDouble() ?: 0.0
                )
            }
            rows = (expenseRows + movementRows).sortedByDescending { it.date ?: Date(0) }
            loading = false
            error = null
        }
        val expenseListener: ListenerRegistration = db.collection("expenses").addSnapshotListener { snapshot, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل المصروفات"; loading = false }
            else if (snapshot != null) { expenseDocs = snapshot.documents; refresh() }
        }
        val movementListener: ListenerRegistration = db.collection("custody_transactions").addSnapshotListener { snapshot, e ->
            if (e != null) { error = e.localizedMessage ?: "تعذر تحميل حركات العهد"; loading = false }
            else if (snapshot != null) { movementDocs = snapshot.documents; refresh() }
        }
        onDispose { expenseListener.remove(); movementListener.remove() }
    }

    val filtered = rows.filter { row ->
        val text = listOf(row.employee, row.type, row.description, row.category, reportMoney(row.amount))
            .joinToString(" ").contains(search.trim(), ignoreCase = true)
        val employee = employeeFilter.isBlank() || row.employee.contains(employeeFilter.trim(), ignoreCase = true)
        val dateText = row.date?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(it) }.orEmpty()
        val afterStart = fromDate.isBlank() || !fromDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) || dateText >= fromDate
        val beforeEnd = toDate.isBlank() || !toDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) || dateText <= toDate
        text && employee && afterStart && beforeEnd
    }
    val income = filtered.filter { it.type == "تمويل عهدة" }.sumOf { it.amount }
    val expenses = filtered.filter { it.type == "مصروف" }.sumOf { it.amount }
    val returned = filtered.filter { it.type == "رد مبلغ" || it.type == "تسوية" }.sumOf { it.amount }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri != null) {
            try {
                val content = buildString {
                    append('\uFEFF')
                    append("التاريخ,الموظف,نوع الحركة,البيان,التصنيف,المبلغ بالجنيه\n")
                    filtered.forEach { row ->
                        append(listOf(
                            csvCell(reportDateText(row.date)), csvCell(row.employee), csvCell(row.type),
                            csvCell(row.description), csvCell(row.category), csvCell(reportMoney(row.amount))
                        ).joinToString(","))
                        append('\n')
                    }
                }
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
                exportMessage = "تم تصدير التقرير بصيغة CSV المتوافقة مع Excel."
            } catch (e: Exception) { exportMessage = "تعذر تصدير الملف: ${e.localizedMessage ?: "خطأ غير معروف"}" }
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri != null) {
            try {
                val bytes = createFinancialPdf(filtered, income, expenses, returned)
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                exportMessage = "تم حفظ تقرير PDF."
            } catch (e: Exception) { exportMessage = "تعذر إنشاء PDF: ${e.localizedMessage ?: "خطأ غير معروف"}" }
        }
    }

    Surface(Modifier.fillMaxSize(), color = Color(0xFFF2F6F4)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("رجوع", color = ReportGreen, fontWeight = FontWeight.Bold) }
                Text("التقارير المالية", color = ReportDark, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("بحث بالبيان أو الموظف أو المبلغ") })
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(employeeFilter, { employeeFilter = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("تصفية باسم الموظف (اختياري)") })
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                OutlinedTextField(fromDate, { fromDate = it }, Modifier.weight(1f), singleLine = true, label = { Text("من تاريخ") }, placeholder = { Text("2026-01-01") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii))
                OutlinedTextField(toDate, { toDate = it }, Modifier.weight(1f), singleLine = true, label = { Text("إلى تاريخ") }, placeholder = { Text("2026-12-31") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii))
            }
            Text("اكتب التاريخ بالصيغة سنة-شهر-يوم", color = ReportMuted, fontSize = 10.sp)
            Spacer(Modifier.height(8.dp))
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = ReportDark), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("النتائج: ${filtered.size} حركة", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("التمويل: ${reportMoney(income)} ج  •  المصروفات: ${reportMoney(expenses)} ج", color = Color(0xFFDDEDE4), fontSize = 12.sp)
                    Text("المبالغ المرتدة/التسويات: ${reportMoney(returned)} ج", color = Color(0xFFDDEDE4), fontSize = 12.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { csvLauncher.launch("تقرير_العهد_والمصروفات.csv") }, enabled = filtered.isNotEmpty(), modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = ReportGreen)) { Text("تصدير Excel") }
                Button(onClick = { pdfLauncher.launch("تقرير_العهد_والمصروفات.pdf") }, enabled = filtered.isNotEmpty(), modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = ReportDark)) { Text("تصدير PDF") }
            }
            if (exportMessage != null) Text(exportMessage.orEmpty(), color = ReportGreen, fontSize = 12.sp)
            if (error != null) Text("تعذر تحميل البيانات: $error", color = Color(0xFFB45309), fontSize = 12.sp)
            when {
                loading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ReportGreen) }
                filtered.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { Text("لا توجد حركات مطابقة للبحث", color = ReportMuted) }
                else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(filtered, key = { "${it.type}_${it.id}" }) { row ->
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.fillMaxWidth().padding(11.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(row.type, color = ReportGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("${reportMoney(row.amount)} جنيه", color = ReportDark, fontWeight = FontWeight.ExtraBold)
                                }
                                Text(row.employee, color = ReportDark, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                if (row.description.isNotBlank()) Text(row.description, color = ReportMuted, fontSize = 12.sp)
                                if (row.category.isNotBlank()) Text("التصنيف: ${row.category}", color = ReportMuted, fontSize = 11.sp)
                                Text(reportDateText(row.date), color = ReportMuted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun createFinancialPdf(
    rows: List<FinancialReportRow>,
    funding: Double,
    expenses: Double,
    returned: Double
): ByteArray {
    val document = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val margin = 36f
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        textSize = 11f
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(21, 63, 53)
        textSize = 19f
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }
    var pageNumber = 0
    var page: PdfDocument.Page? = null
    var y = 0f
    fun startPage() {
        pageNumber++
        page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        y = margin
        val canvas = page!!.canvas
        y += drawPdfText(canvas, "تقرير العهد والمصروفات - مصنع السلامة", margin, y, pageWidth - margin * 2, titlePaint)
        y += 14f
        y += drawPdfText(canvas, "إجمالي التمويل: ${reportMoney(funding)} جنيه | المصروفات: ${reportMoney(expenses)} جنيه | المرتد: ${reportMoney(returned)} جنيه", margin, y, pageWidth - margin * 2, paint)
        y += 18f
    }
    fun finishPage() { page?.let { document.finishPage(it) }; page = null }
    startPage()
    rows.forEachIndexed { index, row ->
        val line = "${index + 1}) ${row.type} | ${row.employee} | ${reportMoney(row.amount)} جنيه\n${row.description}\n${row.category}    ${reportDateText(row.date)}"
        val needed = drawPdfText(null, line, margin, 0f, pageWidth - margin * 2, paint) + 12f
        if (y + needed > pageHeight - margin) { finishPage(); startPage() }
        y += drawPdfText(page!!.canvas, line, margin, y, pageWidth - margin * 2, paint) + 10f
    }
    finishPage()
    val output = ByteArrayOutputStream()
    document.writeTo(output)
    document.close()
    return output.toByteArray()
}

private fun drawPdfText(
    canvas: android.graphics.Canvas?,
    text: String,
    x: Float,
    y: Float,
    width: Float,
    paint: TextPaint
): Float {
    val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt())
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setTextDirection(TextDirectionHeuristics.RTL)
        .setIncludePad(false)
        .build()
    if (canvas != null) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }
    return layout.height.toFloat()
}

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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val AdvGreen=Color(0xFF176B55)
private val AdvDark=Color(0xFF153F35)
private val AdvGold=Color(0xFF9A6A18)
private val AdvBg=Color(0xFFF2F6F4)
private fun advMonth()=SimpleDateFormat("yyyy-MM",Locale.US).format(Date())
private fun advMoney(v:Double)=java.text.DecimalFormat("#,##0.##",java.text.DecimalFormatSymbols(Locale.US)).format(v)
private data class AdvRow(val id: String, val worker: String, val holder: String, val amount: Double)

@Composable
internal fun WorkerAdvanceEntryScreen(custodyHolder:String,createdBy:String,onBack:()->Unit,onSaved:()->Unit){
 var worker by remember{mutableStateOf("")};var amount by remember{mutableStateOf("")};var notes by remember{mutableStateOf("")};var saving by remember{mutableStateOf(false)};var error by remember{mutableStateOf<String?>(null)}
 val value=amount.trim().replace(',','.').toDoubleOrNull()
 val workers=listOf("حلاوة","ياسين","عبده ياسر")
 Surface(Modifier.fillMaxSize(),color=AdvBg){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)){
  TextButton(onClick=onBack){Text("رجوع",color=AdvGreen)}
  Text("تسجيل سلفة عامل",color=AdvDark,fontSize=25.sp,fontWeight=FontWeight.ExtraBold)
  Text("السلفة هتظهر في المصروفات وفي كشف سلف العمال",color=Color.Gray,fontSize=13.sp)
  Spacer(Modifier.height(18.dp));Text("اسم العامل",color=AdvDark,fontWeight=FontWeight.Bold)
  workers.forEach{n->Card(Modifier.fillMaxWidth().padding(vertical=3.dp).clickable{worker=n},colors=CardDefaults.cardColors(containerColor=if(worker==n)Color(0xFFFFE9C7) else Color.White)){Text(n,Modifier.fillMaxWidth().padding(12.dp),color=AdvDark)}}
  OutlinedTextField(amount,{amount=it;error=null},Modifier.fillMaxWidth(),label={Text("مبلغ السلفة بالجنيه")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
  OutlinedTextField(notes,{notes=it},Modifier.fillMaxWidth(),label={Text("ملاحظة (اختياري)")},minLines=2)
  if(error!=null)Text(error!!,color=Color.Red)
  Button(onClick={
   if(worker.isBlank()||value==null||value<=0){error="اختار العامل واكتب مبلغ صحيح.";return@Button}
   saving=true;val db=FirebaseFirestore.getInstance();val aid=UUID.randomUUID().toString();val eid=UUID.randomUUID().toString();val now=Date()
   val advance=hashMapOf<String,Any>("workerName" to worker,"custodyHolder" to custodyHolder,"amount" to value,"createdBy" to createdBy,"notes" to notes.trim(),"monthKey" to advMonth(),"createdAt" to FieldValue.serverTimestamp(),"createdAtLocal" to now,"status" to "active","cleared" to false,"expenseId" to eid)
   val expense=hashMapOf<String,Any>("description" to "سلفة عامل: $worker"+if(notes.isBlank())"" else " - "+notes.trim(),"amount" to value,"currency" to "EGP","employeeName" to custodyHolder,"employeeCode" to "","recordedBy" to createdBy,"createdBy" to createdBy,"category" to "سلف عمال","expenseType" to "worker_advance","advanceWorkerName" to worker,"advanceId" to aid,"needsManagerReview" to false,"reviewStatus" to "not_required","createdAt" to FieldValue.serverTimestamp(),"createdAtLocal" to now,"status" to "active")
   db.runBatch{b->b.set(db.collection("worker_advances").document(aid),advance);b.set(db.collection("expenses").document(eid),expense)}
    .addOnSuccessListener{saving=false;onSaved()}.addOnFailureListener{e->saving=false;error="تعذر تسجيل السلفة ["+((e as? FirebaseFirestoreException)?.code?.name ?: e.javaClass.simpleName)+"]: "+(e.localizedMessage?:"حاول مرة أخرى")}
  },enabled=!saving&&worker.isNotBlank()&&value!=null&&value>0,modifier=Modifier.fillMaxWidth().height(54.dp),colors=ButtonDefaults.buttonColors(containerColor=AdvGold)){Text(if(saving)"جارٍ التسجيل..." else "تسجيل السلفة",fontWeight=FontWeight.Bold)}
 }}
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
    var rows by remember { mutableStateOf<List<AdvRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val registration = db.collection("worker_advances").addSnapshotListener { snapshot, e ->
            if (e != null) {
                error = e.localizedMessage ?: "تعذر تحميل كشف السلف"
                loading = false
            } else if (snapshot != null) {
                rows = snapshot.documents
                    .filter {
                        it.getString("monthKey") == advMonth() &&
                            it.getString("status") == "active" &&
                            it.getBoolean("cleared") != true
                    }
                    .map {
                        AdvRow(
                            it.id,
                            it.getString("workerName").orEmpty(),
                            it.getString("custodyHolder") ?: it.getString("createdBy").orEmpty(),
                            (it.get("amount") as? Number)?.toDouble() ?: 0.0
                        )
                    }
                    .sortedBy { it.worker }
                error = null
                loading = false
            }
        }
        onDispose { registration.remove() }
    }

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
        batch.set(
            db.collection("worker_advance_archives").document(archiveId),
            mapOf(
                "advanceIds" to rows.map { it.id },
                "total" to total,
                "count" to rows.size,
                "createdBy" to createdBy,
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtLocal" to Date(),
                "undone" to false
            )
        )
        rows.forEach { row ->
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
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("رجوع", color = AdvGreen, fontWeight = FontWeight.Bold) }
                Text("سلف العمال", color = AdvDark, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text(
                "كشف الشهر الحالي  •  ${advMonth()}",
                color = Color(0xFF718079),
                fontSize = 12.sp
            )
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
                        Text("إجمالي السلف الحالية", color = Color(0xFFD8E9E1), fontSize = 13.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            advMoney(total) + " جنيه",
                            color = Color.White,
                            fontSize = 27.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("عدد السلف", color = Color(0xFFD8E9E1), fontSize = 12.sp)
                        Text(rows.size.toString(), color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("كشف كل عامل", color = AdvDark, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                "إجمالي كل عامل وتفصيل المبلغ حسب الشخص الذي سجّل السلفة",
                color = Color(0xFF718079),
                fontSize = 11.sp
            )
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
                            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(worker, color = AdvDark, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(
                                        advMoney(workerTotal) + " جنيه",
                                        color = if (workerTotal > 0) AdvGold else Color(0xFF718079),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Spacer(Modifier.height(7.dp))
                                if (sources.isEmpty()) {
                                    Text("لا توجد سلف مسجلة هذا الشهر", color = Color(0xFF89958F), fontSize = 11.sp)
                                } else {
                                    Text("تفصيل المبلغ", color = Color(0xFF718079), fontSize = 10.sp)
                                    Spacer(Modifier.height(4.dp))
                                    sources.forEach { source ->
                                        Row(
                                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(source.first, color = AdvDark, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                advMoney(source.second) + " جنيه",
                                                color = AdvGreen,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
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
                    Text(
                        "التصفية تحفظ الكشف في الأرشيف ولا تحذف المصروفات المسجلة",
                        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
                        color = Color(0xFF718079),
                        fontSize = 10.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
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

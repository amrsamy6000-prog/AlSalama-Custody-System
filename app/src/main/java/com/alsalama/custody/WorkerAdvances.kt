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
private data class AdvRow(val id:String,val worker:String,val amount:Double)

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

@Composable
internal fun WorkerAdvancesManagementScreen(createdBy:String,onBack:()->Unit){
 val db=remember{FirebaseFirestore.getInstance()};var rows by remember{mutableStateOf<List<AdvRow>>(emptyList())};var archives by remember{mutableStateOf<List<Map<String,Any>>>(emptyList())};var loading by remember{mutableStateOf(true)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf<String?>(null)};var clearConfirm by remember{mutableStateOf(false)};var undoConfirm by remember{mutableStateOf(false)}
 DisposableEffect(Unit){
  val a=db.collection("worker_advances").addSnapshotListener{s,e->if(e!=null){error=e.localizedMessage;loading=false}else if(s!=null){rows=s.documents.filter{it.getString("monthKey")==advMonth()&&it.getString("status")=="active"&&it.getBoolean("cleared")!=true}.map{AdvRow(it.id,it.getString("workerName").orEmpty(),(it.get("amount") as? Number)?.toDouble()?:0.0)};loading=false}}
  val b=db.collection("worker_advance_archives").addSnapshotListener{s,e->if(e==null&&s!=null)archives=s.documents.map{mapOf("id" to it.id,"ids" to (it.get("advanceIds") as? List<*>)?.filterIsInstance<String>().orEmpty(),"total" to ((it.get("total") as? Number)?.toDouble()?:0.0),"count" to ((it.get("count") as? Number)?.toInt()?:0),"date" to (it.getTimestamp("createdAt")?.toDate()?:it.getDate("createdAtLocal")?:Date(0)),"undone" to (it.getBoolean("undone")==true))}.sortedByDescending{(it["date"] as Date).time}}
  onDispose{a.remove();b.remove()}
 }
 val total=rows.sumOf{it.amount};val grouped=rows.groupBy{it.worker}.mapValues{it.value.sumOf{r->r.amount}};val latest=archives.firstOrNull{it["undone"]!=true}
 fun clearAll(){if(rows.isEmpty()||rows.size>450||busy)return;busy=true;val id=UUID.randomUUID().toString();val batch=db.batch();batch.set(db.collection("worker_advance_archives").document(id),mapOf("advanceIds" to rows.map{it.id},"total" to total,"count" to rows.size,"createdBy" to createdBy,"createdAt" to FieldValue.serverTimestamp(),"createdAtLocal" to Date(),"undone" to false));rows.forEach{batch.update(db.collection("worker_advances").document(it.id),mapOf("cleared" to true,"archiveId" to id,"clearedAt" to FieldValue.serverTimestamp()))};batch.commit().addOnSuccessListener{busy=false;clearConfirm=false}.addOnFailureListener{e->busy=false;error=e.localizedMessage}}
 fun undo(){val ar=latest?:return;val ids=ar["ids"] as List<String>;if(ids.size>450||busy)return;busy=true;val batch=db.batch();ids.forEach{batch.update(db.collection("worker_advances").document(it),mapOf("cleared" to false,"archiveId" to FieldValue.delete()))};batch.update(db.collection("worker_advance_archives").document(ar["id"] as String),mapOf("undone" to true,"undoneBy" to createdBy,"undoneAt" to FieldValue.serverTimestamp()));batch.commit().addOnSuccessListener{busy=false;undoConfirm=false}.addOnFailureListener{e->busy=false;error=e.localizedMessage}}
 Surface(Modifier.fillMaxSize(),color=AdvBg){Column(Modifier.fillMaxSize().padding(16.dp)){
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){TextButton(onClick=onBack){Text("رجوع",color=AdvGreen)};Text("سلف العمال",color=AdvDark,fontSize=22.sp,fontWeight=FontWeight.Bold)}
  Text("كشف الشهر الحالي • "+advMonth(),color=Color.Gray,fontSize=12.sp)
  Card(Modifier.fillMaxWidth().padding(vertical=10.dp),colors=CardDefaults.cardColors(containerColor=Color.White)){Column(Modifier.padding(14.dp)){Text("إجمالي السلف",color=Color.Gray);Text(advMoney(total)+" جنيه",color=AdvGold,fontSize=25.sp,fontWeight=FontWeight.ExtraBold);Text("عدد العمال: "+grouped.size,color=AdvDark)}}
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(onClick={clearConfirm=true},enabled=rows.isNotEmpty()&&!busy,modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFB83232))){Text("تصفية جميع السلف")};OutlinedButton(onClick={undoConfirm=true},enabled=latest!=null&&!busy,modifier=Modifier.weight(1f)){Text("استرجاع آخر تصفية")}}
  if(error!=null)Text(error!!,color=Color.Red,fontSize=12.sp);Text("كشف كل عامل",color=AdvDark,fontWeight=FontWeight.Bold)
  when{loading->Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator()};rows.isEmpty()->Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){Text("لا توجد سلف مسجلة في الكشف الحالي",color=Color.Gray)};else->LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)){items(grouped.toList()){entry->Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color.White)){Row(Modifier.fillMaxWidth().padding(14.dp),horizontalArrangement=Arrangement.SpaceBetween){Text(entry.first,color=AdvDark,fontWeight=FontWeight.Bold);Text(advMoney(entry.second)+" ج",color=AdvGold,fontWeight=FontWeight.ExtraBold)}}}}}
 }}
 if(clearConfirm)AlertDialog(onDismissRequest={clearConfirm=false},title={Text("تأكيد تصفية جميع السلف")},text={Text("سيتم حفظ "+rows.size+" سلفة بإجمالي "+advMoney(total)+" جنيه. المصروفات لن تُحذف.")},confirmButton={TextButton(onClick={clearAll()}){Text("تأكيد")}},dismissButton={TextButton(onClick={clearConfirm=false}){Text("إلغاء")}})
 if(undoConfirm)AlertDialog(onDismissRequest={undoConfirm=false},title={Text("استرجاع آخر تصفية")},text={Text("سيتم إعادة جميع سلف آخر كشف إلى الكشف الحالي.")},confirmButton={TextButton(onClick={undo()}){Text("استرجاع")}},dismissButton={TextButton(onClick={undoConfirm=false}){Text("إلغاء")}})
}

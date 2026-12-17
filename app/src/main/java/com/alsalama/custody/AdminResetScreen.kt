package com.alsalama.custody

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import android.os.Handler
import android.os.Looper

private const val RESET_WORKER_BASE = "https://alsalama-auth.amrsamy6000.workers.dev"
private const val RESET_CONFIRM_TEXT = "تصفير بيانات مصنع السلامة"

@Composable
internal fun AdminResetScreen(onBack: () -> Unit) {
    var loading by remember { mutableStateOf(false) }
    var challengeId by remember { mutableStateOf<String?>(null) }
    var counts by remember { mutableStateOf<JSONObject?>(null) }
    var confirmation by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showFinalConfirm by remember { mutableStateOf(false) }

    fun request(path: String, body: JSONObject, onResult: (JSONObject?, String?) -> Unit) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) { onResult(null, "جلسة الدخول غير موجودة. سجّل الدخول مرة أخرى."); return }
        loading = true
        user.getIdToken(false).addOnSuccessListener { tokenResult ->
            val idToken = tokenResult.token
            if (idToken.isNullOrBlank()) {
                loading = false
                onResult(null, "تعذر الحصول على رمز التحقق.")
                return@addOnSuccessListener
            }
            Thread {
                var connection: HttpURLConnection? = null
                try {
                    connection = (URL(RESET_WORKER_BASE + path).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"; connectTimeout = 15000; readTimeout = 60000; doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        setRequestProperty("Authorization", "Bearer " + idToken)
                    }
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
                    Handler(Looper.getMainLooper()).post {
                        loading = false
                        if (code in 200..299 && json.optBoolean("ok")) onResult(json, null)
                        else onResult(null, when (json.optString("error")) {
                            "unauthorized" -> "انتهت جلسة الدخول. سجّل الدخول مرة أخرى."
                            "forbidden" -> "الحساب غير مصرح له بتنفيذ هذه العملية."
                            "challenge_expired_or_used" -> "انتهت صلاحية التأكيد. أعد المعاينة."
                            "invalid_confirmation" -> "عبارة التأكيد غير صحيحة."
                            else -> "تعذر تنفيذ الطلب (HTTP " + code + "). حاول مرة أخرى."
                        })
                    }
                } catch (_: Exception) {
                    Handler(Looper.getMainLooper()).post { loading = false; onResult(null, "تعذر الاتصال بالخدمة. تحقق من الإنترنت.") }
                } finally { connection?.disconnect() }
            }.start()
        }.addOnFailureListener {
            loading = false
            onResult(null, "تعذر التحقق من جلسة الدخول.")
        }
    }

    Surface(Modifier.fillMaxSize(), color = Color(0xFFF2F6F4)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("رجوع", color = Color(0xFF176B55), fontWeight = FontWeight.Bold) }
                Text("إدارة النظام", color = Color(0xFF153F35), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            Spacer(Modifier.height(18.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF0E8))) {
                Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("⚠", color = Color(0xFFB54708), fontSize = 38.sp)
                    Text("تصفير جميع البيانات المالية", color = Color(0xFF8A2C0D), fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text("سيتم حذف سجلات المصروفات والعهد والتسويات والسلف وأرشيف السلف فقط. لن يتم حذف حسابات الدخول أو الموظفين أو أسماء العمال أو توكنات الإشعارات.", color = Color(0xFF6F4030), fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 22.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Button(onClick = {
                error = null; result = null; challengeId = null; counts = null; confirmation = ""
                request("/admin-reset/preview", JSONObject()) { data, message ->
                    if (data != null) { challengeId = data.optString("challengeId"); counts = data.optJSONObject("counts") }
                    else error = message
                }
            }, enabled = !loading, modifier = Modifier.fillMaxWidth().height(54.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF176B55))) {
                Text(if (loading) "جارٍ الاتصال..." else "معاينة البيانات قبل التصفير", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            counts?.let { snapshot ->
                Spacer(Modifier.height(16.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("عدد السجلات التي ستُحذف", color = Color(0xFF153F35), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(8.dp))
                        listOf("expenses" to "المصروفات", "custody_transactions" to "حركات العهد", "custody_periods" to "التسويات والإقفالات", "worker_advances" to "سلف العمال", "worker_advance_archives" to "أرشيف السلف").forEach { (key, label) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, color = Color(0xFF153F35), fontSize = 15.sp)
                                Text(snapshot.optInt(key).toString(), color = Color(0xFF176B55), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("للتأكيد النهائي، اكتب العبارة التالية كما هي:", color = Color(0xFF153F35), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(RESET_CONFIRM_TEXT, color = Color(0xFFB42318), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                OutlinedTextField(value = confirmation, onValueChange = { confirmation = it }, modifier = Modifier.fillMaxWidth(), label = { Text("عبارة التأكيد") }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { showFinalConfirm = true }, enabled = !loading && confirmation.trim() == RESET_CONFIRM_TEXT && !challengeId.isNullOrBlank(), modifier = Modifier.fillMaxWidth().height(56.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB42318))) {
                    Text("تأكيد التصفير النهائي", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
            error?.let { Spacer(Modifier.height(12.dp)); Text(it, color = Color(0xFFB42318), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
            result?.let { Spacer(Modifier.height(12.dp)); Text(it, color = Color(0xFF176B55), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
            Spacer(Modifier.height(28.dp))
        }
    }
    if (showFinalConfirm) {
        AlertDialog(
            onDismissRequest = { showFinalConfirm = false },
            title = { Text("تأكيد لا يمكن التراجع عنه") },
            text = { Text("هل أنت متأكد من حذف السجلات المالية التي ظهرت أعدادها في المعاينة؟ لن يمكن استرجاعها من التطبيق.") },
            confirmButton = {
                TextButton(onClick = {
                    showFinalConfirm = false
                    val id = challengeId ?: return@TextButton
                    request("/admin-reset/execute", JSONObject().put("challengeId", id).put("confirmation", confirmation.trim())) { data, message ->
                        if (data != null) {
                            val deleted = data.optJSONObject("deleted") ?: JSONObject()
                            result = "اكتملت العملية. تفاصيل الحذف: " + deleted.toString()
                            challengeId = null; counts = null; confirmation = ""
                        } else error = message
                    }
                }) { Text("نعم، نفّذ التصفير", color = Color(0xFFB42318), fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showFinalConfirm = false }) { Text("إلغاء") } }
        )
    }
}

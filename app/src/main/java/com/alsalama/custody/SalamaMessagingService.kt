// Push notifications are sent only after the corresponding Firestore write succeeds.
package com.alsalama.custody

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val SALAMA_CHANNEL_ID = "salama_updates"
private const val SALAMA_WORKER_URL = "https://alsalama-auth.amrsamy6000.workers.dev/notify"

class SalamaMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        SalamaPush.registerToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.data["title"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.title?.takeIf { it.isNotBlank() }
            ?: "مصنع السلامة"
        val body = message.data["body"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.body?.takeIf { it.isNotBlank() }
            ?: "لديك تحديث جديد."
        SalamaPush.showNotification(this, title, body, message.data["eventType"].orEmpty(), message.data["documentId"].orEmpty(), message.data["employeeName"].orEmpty())
    }
}

internal object SalamaPush {
    fun registerCurrentDevice() {
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token -> registerToken(token) }
    }

    fun registerToken(token: String) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        user.getIdToken(false).addOnSuccessListener { result ->
            val employeeName = result.claims["employee_name"] as? String ?: return@addOnSuccessListener
            val data = mapOf(
                "token" to token,
                "employeeName" to employeeName,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            FirebaseFirestore.getInstance().collection("device_tokens")
                .document(token).set(data, SetOptions.merge())
        }
    }

    fun notifyEvent(eventType: String, documentId: String) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        user.getIdToken(false).addOnSuccessListener { result ->
            val idToken = result.token ?: return@addOnSuccessListener
            Thread {
                var connection: HttpURLConnection? = null
                try {
                    connection = (URL(SALAMA_WORKER_URL).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 10000
                        readTimeout = 15000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Authorization", "Bearer $idToken")
                    }
                    val payload = JSONObject()
                        .put("eventType", eventType)
                        .put("documentId", documentId)
                        .toString()
                    connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    // Record delivery outcome without logging employee data or tokens.
                    val responseCode = connection.responseCode
                    val responseBody = (if (responseCode in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    if (responseCode !in 200..299) {
                        Log.w("SalamaPush", "Notification request failed: HTTP $responseCode")
                    } else {
                        Log.i("SalamaPush", "Notification request accepted: HTTP $responseCode")
                    }
                } catch (_: Exception) {
                } finally {
                    connection?.disconnect()
                }
            }.start()
        }
    }

    fun showNotification(context: android.content.Context, title: String, body: String, eventType: String, documentId: String, employeeName: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                SALAMA_CHANNEL_ID, "تحديثات العهد والمصروفات", NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "إشعارات المصروفات وتمويل وتصفية العهد" }
            manager.createNotificationChannel(channel)
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            putExtra("salama_event_type", eventType)
            putExtra("salama_document_id", documentId)
            putExtra("salama_employee_name", employeeName)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context, documentId.hashCode(), it,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            )
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, SALAMA_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }.setSmallIcon(R.drawable.ic_launcher_salama)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setDefaults(Notification.DEFAULT_ALL)
            .build()
        manager.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
    }
}

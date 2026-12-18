// Push notifications are sent only after the corresponding Firestore write succeeds.
package com.alsalama.custody

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.PI
import kotlin.math.sin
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

// Version bump forces Android to create a fresh channel and apply the supplied Nice notification tone.
private const val SALAMA_CHANNEL_ID = "salama_updates_v5"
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
    fun playNotificationSound() {
        // Original four-note Salama signature: short, warm ascending chime.
        // Generated in memory so no bundled copyrighted sound or external file is needed.
        val sampleRate = 44_100
        val durationMs = 820
        val samples = ShortArray(sampleRate * durationMs / 1_000)
        val notes = listOf(
            Triple(523.25, 0.00, 0.15),
            Triple(659.25, 0.16, 0.15),
            Triple(783.99, 0.34, 0.17),
            Triple(1_046.50, 0.55, 0.20)
        )
        for (i in samples.indices) {
            val time = i.toDouble() / sampleRate
            var value = 0.0
            for ((frequency, start, length) in notes) {
                val localTime = time - start
                if (localTime >= 0.0 && localTime < length) {
                    val attack = (localTime / 0.012).coerceIn(0.0, 1.0)
                    val release = ((length - localTime) / 0.055).coerceIn(0.0, 1.0)
                    val envelope = minOf(attack, release)
                    val fundamental = sin(2.0 * PI * frequency * localTime)
                    val overtone = 0.16 * sin(2.0 * PI * frequency * 2.4 * localTime)
                    value += (fundamental + overtone) * envelope * 0.19
                }
            }
            samples[i] = (value.coerceIn(-0.8, 0.8) * Short.MAX_VALUE).toInt().toShort()
        }
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        try {
            track.write(samples, 0, samples.size)
            track.play()
            Handler(Looper.getMainLooper()).postDelayed({
                try {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
                } catch (_: IllegalStateException) {
                } finally {
                    track.release()
                }
            }, durationMs.toLong() + 180L)
        } catch (_: Exception) {
            track.release()
        }
    }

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
            ).apply {
                description = "إشعارات المصروفات وتمويل وتصفية العهد"
                setSound(
                    Uri.parse("android.resource://${context.packageName}/${R.raw.nice_notification}"),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }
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
        val notificationTag = "salama:${employeeName}:${eventType}:${documentId}"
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
            .addExtras(Bundle().apply {
                putString("salama_employee_name", employeeName)
                putString("salama_event_type", eventType)
                putString("salama_document_id", documentId)
            })
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setDefaults(0)
            .build()
        // A stable tag lets the app remove this exact employee's badge contribution when read.
        manager.notify(notificationTag, 0, notification)
    }

    fun clearNotificationsForEmployee(context: android.content.Context, employeeName: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val names = when (employeeName) {
            "عمرو", "عمرو سامي" -> setOf("عمرو", "عمرو سامي")
            else -> setOf(employeeName)
        }
        manager.activeNotifications
            .filter { active ->
                val storedName = active.notification.extras?.getString("salama_employee_name")
                storedName in names || names.any { name ->
                    active.tag?.startsWith("salama:$name:") == true
                }
            }
            .forEach { active -> manager.cancel(active.tag, active.id) }
    }
}

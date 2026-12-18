package com.alsalama.custody

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Installs Play Integrity App Check before Authentication or Firestore is used.
 * Enforcement is enabled separately in the Firebase Console after the signed
 * APK certificate has been registered.
 */
class SalamaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notifications = getSystemService(NotificationManager::class.java)
            notifications.createNotificationChannel(
                NotificationChannel(
                    "salama_updates_v3",
                    "تحديثات العهد والمصروفات",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "إشعارات المصروفات وتمويل وتصفية العهد"
                    setSound(
                        Uri.parse("android.resource://$packageName/${R.raw.nice_notification}"),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                }
            )
        }
        FirebaseApp.initializeApp(this)
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            PlayIntegrityAppCheckProviderFactory.getInstance()
        )
    }
}

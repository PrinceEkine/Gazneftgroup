package com.gazneftgroup.mail.core.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gazneftgroup.mail.MainActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * New-mail push. At 1M users, push-not-poll is the difference between a
 * backend that idles and one that melts: devices stay quiet until the server
 * says something changed.
 *
 * Token registry lives at /users/{uid}/fcmTokens/{token} so a server-side
 * mail watcher (or admin broadcast) can target users.
 */
@AndroidEntryPoint
class MailMessagingService : FirebaseMessagingService() {

    @Inject lateinit var firestore: FirebaseFirestore


    override fun onNewToken(token: String) {
        // Signed-out installs register after sign-in instead (AuthRepository).
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        // Injected: the app's NAMED database with its configured settings.
        // getInstance() with no id is "(default)", where nothing reads these
        // tokens and no rules allow the write.
        firestore
            .collection("users").document(uid)
            .collection("fcmTokens").document(token)
            .set(
                mapOf(
                    "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                    "platform" to "android",
                ),
                SetOptions.merge(),
            )
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title
            ?: message.data["title"]
            ?: "New mail"
        val body = message.notification?.body
            ?: message.data["snippet"]
            ?: ""

        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "New mail", NotificationManager.IMPORTANCE_DEFAULT)
        )

        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                putExtra("accountId", message.data["accountId"])
                putExtra("messageUid", message.data["uid"])
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        NotificationManagerCompat.from(this).notify(
            body.hashCode(),
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .build(),
        )
    }

    private companion object {
        const val CHANNEL_ID = "gnmail_new_mail"
    }
}

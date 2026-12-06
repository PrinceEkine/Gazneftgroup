package com.gazneftgroup.mail

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.gazneftgroup.mail.ui.navigation.GazneftNavGraph
import com.gazneftgroup.mail.ui.theme.GazneftTheme
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    // Android 13+ shows no notifications at all until the user grants this.
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* either answer is fine */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        maybeAskForNotifications()
        setContent {
            GazneftTheme {
                GazneftNavGraph()
            }
        }
    }

    /** Ask once a user is signed in (new-mail alerts are meaningless before that). */
    private fun maybeAskForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (FirebaseAuth.getInstance().currentUser == null) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

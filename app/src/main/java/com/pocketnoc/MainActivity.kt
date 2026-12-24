package com.pocketnoc

import com.pocketnoc.worker.GuardService
import android.content.Intent
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.pocketnoc.data.NocStorage
import com.pocketnoc.ui.PocketNocApp
import com.pocketnoc.ui.syncSavedAppLanguage
import com.pocketnoc.ui.wrapLanguageContext
import com.pocketnoc.worker.MonitorWorker

class MainActivity : FragmentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(wrapLanguageContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        syncSavedAppLanguage(this)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val storage = NocStorage(applicationContext)
        val settings = storage.loadSettings()
        if (settings.backgroundAlertsEnabled) {
            MonitorWorker.schedule(applicationContext, true, settings.backgroundIntervalMinutes)
        }
        if (settings.continuousMonitoringEnabled) {
            runCatching {
                ContextCompat.startForegroundService(
                    applicationContext,
                    Intent(applicationContext, GuardService::class.java)
                )
            }
        }

        setContent {
            PocketNocApp(storage = storage)
        }
    }
}

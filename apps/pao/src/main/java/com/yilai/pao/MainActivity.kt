package com.yilai.pao

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.yilai.pao.data.db.RunRepository
import com.yilai.pao.data.repository.InsightsRepository
import com.yilai.pao.data.repository.SettingsRepository
import com.yilai.pao.service.RunTrackingService
import com.yilai.pao.ui.AppNavigation
import com.yilai.pao.ui.theme.PaoTheme

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "pao"))
    }


    private lateinit var runRepository: RunRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var insightsRepository: InsightsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()

        runRepository = RunRepository.getInstance(applicationContext)
        settingsRepository = SettingsRepository(applicationContext)
        insightsRepository = InsightsRepository(runRepository, settingsRepository)

        setContent {
            PaoTheme {
                PermissionRequester()

                AppNavigation(
                    runRepository = runRepository,
                    insightsRepository = insightsRepository,
                    settingsRepository = settingsRepository,
                    onStartRunClick = { sendServiceCommand(RunTrackingService.ACTION_START) },
                    onPauseRunClick = { sendServiceCommand(RunTrackingService.ACTION_PAUSE) },
                    onResumeRunClick = { sendServiceCommand(RunTrackingService.ACTION_RESUME) },
                    onStopRunClick = { sendServiceCommand(RunTrackingService.ACTION_STOP) }
                )
            }
        }
    }

    private fun sendServiceCommand(action: String) {
        Intent(this, RunTrackingService::class.java).also { intent ->
            intent.action = action
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }
}

@Composable
fun PermissionRequester() {
    val permissionLauncher = com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher("pao") { _ -> }

    LaunchedEffect(Unit) {
        val permissionsToRequest = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            permissionsToRequest.add(Manifest.permission.ACTIVITY_RECOGNITION)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        permissionLauncher.launch(permissionsToRequest.toTypedArray())
    }
}

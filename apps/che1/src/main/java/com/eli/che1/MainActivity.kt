package com.eli.che1

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eli.che1.location.AndroidParkingLocationProvider
import com.eli.che1.obd.AndroidObdTransportFactory
import com.eli.che1.shared.CarSuiteRepository
import com.eli.che1.ui.CarSuiteRoot
import com.eli.che1.ui.theme.Che1Theme

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "che1"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        setContent {
            Che1Theme {
                val appContext = applicationContext
                val vm: CarSuiteViewModel = viewModel(
                    factory = remember(appContext) {
                        CarSuiteViewModel.Factory(
                            store = CarSuiteRepository.fromContext(appContext),
                            obdTransportFactory = AndroidObdTransportFactory(appContext),
                            parkingLocationProvider = AndroidParkingLocationProvider(appContext)
                        )
                    }
                )
                CarSuiteRoot(viewModel = vm)
            }
        }
    }
}

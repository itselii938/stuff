package com.eli.calculator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.eli.calculator.ui.theme.CalculatorTheme
import kotlinx.coroutines.launch

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "calculator"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        // Warm every supported currency once at open, off the main thread; offline just keeps the cache.
        lifecycleScope.launch { UnitConverterEngine.refreshLiveCurrencyRates(applicationContext) }
        setContent {
            CalculatorTheme {
                CalculatorApp()
            }
        }
    }
}

package com.eli.learn

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.eli.learn.data.LearnRepository
import com.eli.learn.ui.LearnScreen
import com.yilai.stuff.core.StuffImmersionStore
import com.yilai.stuff.core.StuffResume
import com.yilai.stuff.core.StuffThemeRoot
import com.yilai.stuff.core.profiles.StuffProfileContext

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(StuffProfileContext.wrap(newBase, "learn"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        StuffImmersionStore.load(this)
        val repository = LearnRepository(this)
        setContent {
            var activeTab by rememberSaveable { mutableStateOf("cards") }
            StuffThemeRoot {
                LearnScreen(
                    repository = repository,
                    initialTab = activeTab,
                    onTabChanged = { activeTab = it }
                )
            }
        }
    }
}

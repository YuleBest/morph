package com.yule.morph

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yule.morph.ui.MorphApp
import com.yule.morph.ui.TabNavigationBus
import com.yule.morph.ui.SharedInputBus

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SharedInputBus.consume(intent)
        TabNavigationBus.consume(intent)
        enableEdgeToEdge()
        setContent {
            MorphApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        SharedInputBus.consume(intent)
        TabNavigationBus.consume(intent)
    }
}

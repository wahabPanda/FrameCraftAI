package com.framecraft.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.framecraft.ai.ui.navigation.FrameCraftRoot
import com.framecraft.ai.ui.theme.FrameCraftTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as FrameCraftApp
        setContent {
            FrameCraftTheme {
                FrameCraftRoot(container = app.container)
            }
        }
    }
}

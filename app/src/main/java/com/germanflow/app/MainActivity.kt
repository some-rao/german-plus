package com.germanflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.germanflow.app.ui.navigation.GermanFlowApp
import com.germanflow.app.ui.theme.GermanFlowTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GermanFlowTheme {
                GermanFlowApp()
            }
        }
    }
}

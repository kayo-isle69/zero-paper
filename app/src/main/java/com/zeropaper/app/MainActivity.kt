package com.zeropaper.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.zeropaper.app.ui.ZeroPaperApp
import com.zeropaper.app.ui.theme.ZeroPaperTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ZeroPaperTheme {
                ZeroPaperApp()
            }
        }
    }
}

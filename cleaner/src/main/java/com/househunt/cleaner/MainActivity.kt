package com.househunt.cleaner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.househunt.cleaner.ui.ClearwellApp
import com.househunt.cleaner.ui.theme.ClearwellTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ClearwellTheme {
                ClearwellApp()
            }
        }
    }
}

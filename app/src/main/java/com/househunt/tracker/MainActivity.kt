package com.househunt.tracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.househunt.tracker.ui.HouseHuntApp
import com.househunt.tracker.ui.HouseHuntViewModel
import com.househunt.tracker.ui.theme.HouseHuntTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HouseHuntTheme {
                val viewModel: HouseHuntViewModel = viewModel()
                HouseHuntApp(viewModel)
            }
        }
    }
}

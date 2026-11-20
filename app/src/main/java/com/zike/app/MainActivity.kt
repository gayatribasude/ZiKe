package com.zike.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zike.app.ui.AppViewModel
import com.zike.app.ui.ZiKeApp
import com.zike.app.ui.theme.ZiKeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ZiKeTheme {
                ZiKeApp(viewModel<AppViewModel>())
            }
        }
    }
}

package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.ui.ChatViewModel
import com.example.ui.ChepeAppScreen
import com.example.ui.ChepeViewModelFactory
import com.example.ui.theme.ChepeIaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before rendering UI or creating ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val chatViewModel: ChatViewModel = viewModel(
                factory = ChepeViewModelFactory(application)
            )
            val uiState by chatViewModel.uiState.collectAsStateWithLifecycle()

            ChepeIaTheme(darkTheme = uiState.isDarkTheme) {
                ChepeAppScreen(viewModel = chatViewModel)
            }
        }
    }
}

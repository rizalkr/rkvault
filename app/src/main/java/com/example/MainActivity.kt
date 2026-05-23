package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import com.example.data.AppDatabase
import com.example.data.FinanceRepository
import com.example.ui.FinFlowViewModel
import com.example.ui.FinFlowViewModelFactory
import com.example.ui.MainNavigationContainer
import com.example.ui.theme.FinFlowTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Support modern immersive full bleed screen design
        enableEdgeToEdge()

        // Initialize SQLite Offline DB and Repositories
        val database = AppDatabase.getDatabase(this)
        val repository = FinanceRepository(database)

        // Setup unified ViewModel state machine
        val viewModel = ViewModelProvider(
            this,
            FinFlowViewModelFactory(application, repository)
        )[FinFlowViewModel::class.java]

        setContent {
            FinFlowTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    // The App will handle safeDrawing padding internally
                    MainNavigationContainer(viewModel)
                }
            }
        }
    }
}

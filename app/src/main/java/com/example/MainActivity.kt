package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.BeeAiAppScreen
import com.example.viewmodel.BeeAiViewModel

class MainActivity : ComponentActivity() {
  private val viewModel: BeeAiViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      BeeAiAppScreen(viewModel = viewModel)
    }
  }
}

package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.EditorScreen
import com.example.ui.theme.SurendraEngineTheme
import com.example.viewmodel.EngineViewModel

class MainActivity : ComponentActivity() {

    private val engineViewModel: EngineViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            SurendraEngineTheme {
                EditorScreen(viewModel = engineViewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        engineViewModel.filamentController.startRenderLoop()
    }

    override fun onPause() {
        super.onPause()
        engineViewModel.filamentController.pauseRenderLoop()
    }
}

package com.gratus.antaraal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.gratus.antaraal.screens.AboutScreen
import com.gratus.antaraal.ui.AntaraalTheme

class AboutActivity: ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            _root_ide_package_.com.gratus.antaraal.ui.AntaraalTheme {
                _root_ide_package_.com.gratus.antaraal.screens.AboutScreen(
                    onBackPressed = { finish() }
                )
            }
        }
    }
}

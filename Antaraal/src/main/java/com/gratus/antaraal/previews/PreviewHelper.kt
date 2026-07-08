package com.gratus.antaraal.previews

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.gratus.antaraal.ui.AntaraalTheme
import com.gratus.antaraal.util.*

@Composable
fun PreviewWrapper(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    
    // Safely initialize global preferences for previews
    if (!isPrefsInitialized) {
        prefs = context.getSharedPreferences("preview_prefs", Context.MODE_PRIVATE)
    }
    
    // Initialize utility classes if needed for previews
    try {
        AppLimits.init(context)
    } catch (_: Exception) {}
    


    try {
        WebsiteBlocklist.init(context)
    } catch (_: Exception) {}

    try {
        WebsiteLimits.init(context)
    } catch (_: Exception) {}

    AntaraalTheme(darkTheme = darkTheme) {
        content()
    }
}

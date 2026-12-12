package com.cataiyst.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The app's one theme boundary. Expressive motion is the default for the whole shell; dense
 * surfaces (the editor, the terminal) opt into [MotionScheme.standard] where spring overshoot would
 * make text hard to follow.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Root(hub: AppHub) {
    MaterialExpressiveTheme(
        colorScheme = CataiystColorScheme(),
        motionScheme = MotionScheme.expressive(),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            AppRoot(hub = hub)
        }
    }
}

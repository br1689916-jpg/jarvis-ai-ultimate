package com.jarvisai.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun JarvisLensCombinedScreen(
    onAsk: (String) -> Unit,
    onAskImage: (String, String) -> Unit
) {
    var mode by remember { mutableStateOf("Lens Tools") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = { mode = "Lens Tools" }) {
                Text(if (mode == "Lens Tools") "✓ Translate • Search • Talk" else "Translate • Search • Talk")
            }
            TextButton(onClick = { mode = "Photo Analysis" }) {
                Text(if (mode == "Photo Analysis") "✓ Photo Analysis" else "Photo Analysis")
            }
        }
        Box(Modifier.weight(1f)) {
            if (mode == "Lens Tools") JarvisLensToolsScreen(onAsk)
            else JarvisLensVisionScreen(onAsk, onAskImage)
        }
    }
}

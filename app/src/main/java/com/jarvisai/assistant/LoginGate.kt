package com.jarvisai.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.security.MessageDigest

/** Local device PIN gate. This is not a cloud account or remote identity verification. */
@Composable
fun LoginGate(store: SecureStore, content: @Composable () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var unlocked by remember { mutableStateOf(false) }
    val savedHash = store.get("login_pin_sha256", "")
    if (unlocked) { content(); return }
    val setup = savedHash.isBlank()
    MaterialTheme(colorScheme = darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF12D9FF))) {
        Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color(0xFF020810)) {
            Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("JARVIS AI", style = MaterialTheme.typography.headlineLarge, color = androidx.compose.ui.graphics.Color(0xFF12D9FF))
                Spacer(Modifier.height(12.dp))
                Text(if (setup) "Create a 6-digit local PIN" else "Enter your JARVIS PIN", color = MaterialTheme.colorScheme.onBackground)
                OutlinedTextField(value = pin, onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin = it }, label = { Text("6-digit PIN") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    if (pin.length != 6) error = "PIN must contain exactly 6 digits"
                    else if (setup) {
                        val saved = store.put("login_pin_sha256", hashPin(pin))
                        if (saved) unlocked = true else error = "Secure storage unavailable. Login PIN not saved."
                    } else if (hashPin(pin) == savedHash) unlocked = true
                    else { pin = ""; error = "Incorrect PIN" }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (setup) "CREATE PIN & CONTINUE" else "UNLOCK JARVIS") }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                Text("PIN is stored encrypted on this phone. It is not an online account.", color = androidx.compose.ui.graphics.Color.LightGray, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun hashPin(pin: String): String = MessageDigest.getInstance("SHA-256")
    .digest(pin.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

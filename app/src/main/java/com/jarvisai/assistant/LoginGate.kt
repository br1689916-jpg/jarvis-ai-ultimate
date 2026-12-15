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

/** Local device password gate. This is not a cloud account or remote identity verification. */
@Composable
fun LoginGate(store: SecureStore, content: @Composable () -> Unit) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var unlocked by remember { mutableStateOf(false) }
    val savedHash = store.get("login_password_sha256", "")
    if (unlocked) { content(); return }
    val setup = savedHash.isBlank()
    MaterialTheme(colorScheme = darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF12D9FF))) {
        Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color(0xFF020810)) {
            Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("JARVIS AI", style = MaterialTheme.typography.headlineLarge, color = androidx.compose.ui.graphics.Color(0xFF12D9FF))
                Spacer(Modifier.height(12.dp))
                Text(if (setup) "Create a password (8–64 characters)" else "Enter your JARVIS password", color = MaterialTheme.colorScheme.onBackground)
                OutlinedTextField(
                    value = password,
                    onValueChange = { if (it.length <= 64) password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    if (password.length < 8) error = "Password must contain at least 8 characters"
                    else if (setup) {
                        val saved = store.put("login_password_sha256", hashPassword(password))
                        if (saved) unlocked = true else error = "Secure storage unavailable. Password not saved."
                    } else if (hashPassword(password) == savedHash) unlocked = true
                    else { password = ""; error = "Incorrect password" }
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (setup) "CREATE PASSWORD & CONTINUE" else "UNLOCK JARVIS")
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                Text("Password hash is stored through JARVIS encrypted local storage. This is a local app lock, not an online account.", color = androidx.compose.ui.graphics.Color.LightGray, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun hashPassword(password: String): String = MessageDigest.getInstance("SHA-256")
    .digest(password.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

package com.jarvisai.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** On-device password gate. Existing PIN users verify the old PIN once, then migrate to a password. */
@Composable
fun LoginGate(store: SecureStore, content: @Composable () -> Unit) {
    var oldPin by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var unlocked by remember { mutableStateOf(false) }
    var migrationVerified by remember { mutableStateOf(false) }

    val savedHash = store.get("login_password_hash", "")
    val savedSalt = store.get("login_password_salt", "")
    val legacyPinHash = store.get("login_pin_sha256", "")
    val hasPassword = savedHash.isNotBlank() && savedSalt.isNotBlank()
    val needsLegacyMigration = !hasPassword && legacyPinHash.isNotBlank()

    if (unlocked) {
        content()
        return
    }

    val setup = !hasPassword && (!needsLegacyMigration || migrationVerified)
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF12D9FF), background = Color(0xFF020810))) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF020810)) {
            Column(
                Modifier.fillMaxSize().padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("JARVIS AI", style = MaterialTheme.typography.headlineLarge, color = Color(0xFF12D9FF))
                Spacer(Modifier.height(12.dp))
                Text(
                    when {
                        hasPassword -> "Enter your JARVIS password"
                        needsLegacyMigration && !migrationVerified -> "Enter your old 6-digit PIN once"
                        else -> "Create a secure password"
                    },
                    color = Color.White
                )

                if (needsLegacyMigration && !migrationVerified) {
                    OutlinedTextField(
                        value = oldPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) oldPin = it },
                        label = { Text("Current 6-digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        if (oldPin.length != 6) error = "Enter your current 6-digit PIN"
                        else if (sha256(oldPin) == legacyPinHash) {
                            migrationVerified = true
                            oldPin = ""
                            error = ""
                        } else {
                            oldPin = ""
                            error = "Incorrect old PIN"
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("VERIFY OLD PIN") }
                } else if (hasPassword) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; error = "" },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        val valid = runCatching {
                            val salt = Base64.decode(savedSalt, Base64.NO_WRAP)
                            constantTimeEquals(derive(password, salt), Base64.decode(savedHash, Base64.NO_WRAP))
                        }.getOrDefault(false)
                        if (valid) unlocked = true
                        else { password = ""; error = "Incorrect password" }
                    }, modifier = Modifier.fillMaxWidth()) { Text("UNLOCK JARVIS") }
                } else {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; error = "" },
                        label = { Text("New password (8+ characters)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it; error = "" },
                        label = { Text("Confirm password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        when {
                            password.length < 8 -> error = "Password must be at least 8 characters"
                            password != confirmation -> error = "Passwords do not match"
                            else -> {
                                val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
                                val saltText = Base64.encodeToString(salt, Base64.NO_WRAP)
                                val hashText = Base64.encodeToString(derive(password, salt), Base64.NO_WRAP)
                                val saltSaved = store.put("login_password_salt", saltText)
                                val hashSaved = saltSaved && store.put("login_password_hash", hashText)
                                if (hashSaved) {
                                    store.remove("login_pin_sha256")
                                    unlocked = true
                                } else {
                                    error = "Secure storage unavailable. Password was not saved."
                                }
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("SAVE PASSWORD & CONTINUE") }
                }

                if (error.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Password is protected on this phone. It is not an online account. Keep it safe; there is no cloud password reset.",
                    color = Color.LightGray,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

private fun derive(password: String, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(password.toCharArray(), salt, 120000, 256)
    return try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
        spec.clearPassword()
    }
}

private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean =
    MessageDigest.isEqual(a, b)

private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

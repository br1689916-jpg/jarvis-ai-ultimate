package com.jarvisai.assistant

import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Local password gate with backward-compatible migration:
 * - PBKDF2 password hashes from the earlier password gate
 * - SHA-256 password hashes from the integration build
 * - legacy six-digit PIN hashes
 */
@Composable
fun LoginGate(store: SecureStore, content: @Composable () -> Unit) {
    var oldPin by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var unlocked by remember { mutableStateOf(false) }
    var migrationVerified by remember { mutableStateOf(false) }

    val pbkdfHash = store.get("login_password_hash", "")
    val pbkdfSalt = store.get("login_password_salt", "")
    val shaPassword = store.get("login_password_sha256", "")
    val legacyPin = store.get("login_pin_sha256", "")
    val hasPbkdfPassword = pbkdfHash.isNotBlank() && pbkdfSalt.isNotBlank()
    val hasShaPassword = shaPassword.isNotBlank()
    val needsPinMigration = !hasPbkdfPassword && !hasShaPassword && legacyPin.isNotBlank()
    val hasPassword = hasPbkdfPassword || hasShaPassword

    if (unlocked) {
        content()
        return
    }

    val setup = !hasPassword && (!needsPinMigration || migrationVerified)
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
                        needsPinMigration && !migrationVerified -> "Verify your previous 6-digit PIN"
                        else -> "Create a secure password"
                    },
                    color = Color.White
                )

                if (needsPinMigration && !migrationVerified) {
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
                        else if (sha256Hex(oldPin) == legacyPin) {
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
                        onValueChange = { if (it.length <= 64) { password = it; error = "" } },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        val valid = when {
                            hasPbkdfPassword -> runCatching {
                                val salt = Base64.decode(pbkdfSalt, Base64.NO_WRAP)
                                MessageDigest.isEqual(derive(password, salt), Base64.decode(pbkdfHash, Base64.NO_WRAP))
                            }.getOrDefault(false)
                            else -> sha256Hex(password) == shaPassword
                        }
                        if (valid) {
                            if (hasShaPassword) {
                                if (savePbkdfPassword(store, password)) store.remove("login_password_sha256")
                            }
                            unlocked = true
                            password = ""
                        } else {
                            password = ""
                            error = "Incorrect password"
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("UNLOCK JARVIS") }
                } else {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { if (it.length <= 64) { password = it; error = "" } },
                        label = { Text("New password (8–64 characters)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { if (it.length <= 64) { confirmation = it; error = "" } },
                        label = { Text("Confirm password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        when {
                            password.length < 8 -> error = "Password must be at least 8 characters"
                            password != confirmation -> error = "Passwords do not match"
                            savePbkdfPassword(store, password) -> {
                                store.remove("login_pin_sha256")
                                store.remove("login_password_sha256")
                                unlocked = true
                                password = ""
                                confirmation = ""
                            }
                            else -> error = "Secure storage unavailable. Password was not saved."
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("SAVE PASSWORD & CONTINUE") }
                }

                if (error.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Password is protected on this phone. This is a local app lock, not an online account. Keep your password safe.",
                    color = Color.LightGray,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

private fun savePbkdfPassword(store: SecureStore, password: String): Boolean {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val saltText = Base64.encodeToString(salt, Base64.NO_WRAP)
    val hashText = Base64.encodeToString(derive(password, salt), Base64.NO_WRAP)
    return runCatching {
        store.put("login_password_salt", saltText)
        store.put("login_password_hash", hashText)
        true
    }.getOrDefault(false)
}

private fun derive(password: String, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(password.toCharArray(), salt, 120000, 256)
    return try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
        spec.clearPassword()
    }
}

private fun sha256Hex(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

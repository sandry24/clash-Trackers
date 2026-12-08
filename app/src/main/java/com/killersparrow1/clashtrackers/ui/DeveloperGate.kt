package com.killersparrow1.clashtrackers.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import java.security.MessageDigest

/** The password asked after the 11 taps. Only a salted SHA-256 of it is kept in the app, never the password itself. */
object DeveloperGate {
    private const val SALT = "clash-trackers-dev:"
    private const val HASH = "78619ddaab76e8e1b9cf73017fce8fa6da15bb18c101b29cc01d779965ed8fe8"

    fun accepts(input: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256").digest((SALT + input.trim()).toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return MessageDigest.isEqual(hex.toByteArray(), HASH.toByteArray())
    }
}

@Composable
fun DeveloperPasswordDialog(onUnlocked: () -> Unit, onCancel: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    fun submit() { if (DeveloperGate.accepts(text)) onUnlocked() else { wrong = true; text = "" } }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Developer options") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; wrong = false },
                    label = { Text("Password") },
                    singleLine = true,
                    isError = wrong,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
                if (wrong) Text("Wrong password", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { submit() }) { Text("Unlock") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

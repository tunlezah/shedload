package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.sticker.ScannedCode
import io.github.tunlezah.shedload.sticker.printedCodeFromTyping

@Composable
fun TypeCodeDialog(onCode: (String) -> Unit, onDismiss: () -> Unit) = CodeDialog(
    title = "Type the code",
    text = "It’s printed on the sticker, next to the QR code.",
    confirm = "Open",
    dismiss = "Cancel",
    onCode = onCode,
    onDismiss = onDismiss,
)

@Composable
fun UnknownCodeDialog(code: ScannedCode.Other, onCode: (String) -> Unit, onDismiss: () -> Unit) = CodeDialog(
    title = if (code.isWebAddress) "This isn’t a box sticker" else "This isn’t a sticker Shedload knows",
    text = if (code.isWebAddress) {
        "It holds a web address, which Shedload won’t open. To use it as a box sticker anyway, give it a code."
    } else {
        "It may be from another brand. To use it anyway, type the code printed on it, or make one up."
    },
    confirm = "Use it",
    dismiss = "Keep scanning",
    onCode = onCode,
    onDismiss = onDismiss,
)

@Composable
private fun CodeDialog(
    title: String,
    text: String,
    confirm: String,
    dismiss: String,
    onCode: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var typed by rememberSaveable { mutableStateOf("") }
    val code = printedCodeFromTyping(typed)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
                Text(text)
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text("Box code") },
                    placeholder = { Text("N1") },
                    supportingText = { Text("Letters, numbers and dashes") },
                    isError = typed.isNotBlank() && code == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { code?.let(onCode) }),
                )
            }
        },
        confirmButton = {
            Button({ code?.let(onCode) }, Modifier.heightIn(min = SmallestTarget), enabled = code != null) { Text(confirm) }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = SmallestTarget)) { Text(dismiss) }
        },
    )
}

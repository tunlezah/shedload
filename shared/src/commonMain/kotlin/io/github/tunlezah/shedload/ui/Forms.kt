package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

/**
 * A page of fields with a save button that stays in thumb reach above the keyboard.
 *
 * @param changed whether leaving now would lose something, so Back should ask first
 */
@Composable
fun FormPage(
    saveLabel: String,
    changed: Boolean,
    messages: SnackbarHostState,
    onSave: () -> Unit,
    onBack: () -> Unit,
    canSave: Boolean = true,
    fields: @Composable ColumnScope.() -> Unit,
) {
    var leaving by remember { mutableStateOf(false) }
    val leave = { if (changed) leaving = true else onBack() }
    OnPhoneBack(enabled = changed, leave)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                Arrangement.spacedBy(16.dp),
            ) {
                TopRow(leave)
                fields()
            }
            // A save that failed leaves the page open, so this is where it has to say so.
            Messages(messages)
            MainButton(
                saveLabel,
                onSave,
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                enabled = canSave,
            )
        }
    }

    if (leaving) {
        ConfirmDialog(
            title = "Leave without saving?",
            text = "What you typed on this page will be lost.",
            confirm = "Leave",
            dismiss = "Stay",
            onConfirm = {
                leaving = false
                onBack()
            },
            onDismiss = { leaving = false },
        )
    }
}

@Composable
fun FormField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    hint: String? = null,
    lines: Int = 1,
    options: KeyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = hint?.let { { Text(it) } },
        singleLine = lines == 1,
        minLines = lines,
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = if (lines == 1) options else KeyboardOptions(KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A field that only takes one of [choices]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoiceField(label: String, value: String, choices: List<String>, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(open, { open = false }) {
            for (choice in choices) {
                DropdownMenuItem(
                    text = { Text(choice, style = MaterialTheme.typography.bodyLarge) },
                    onClick = {
                        onChange(choice)
                        open = false
                    },
                    modifier = Modifier.heightIn(min = SmallestTarget),
                )
            }
        }
    }
}

/** Looks like the other fields, but opens a page to choose from. */
@Composable
fun PickField(label: String, value: String, onClick: () -> Unit) = Surface(
    onClick = onClick,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier.fillMaxWidth().heightIn(min = SmallestTarget),
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    dismiss: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { Button(onConfirm, Modifier.heightIn(min = SmallestTarget)) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss, Modifier.heightIn(min = SmallestTarget)) { Text(dismiss) } },
    )
}

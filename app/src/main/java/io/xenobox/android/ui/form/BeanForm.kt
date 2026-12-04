package io.xenobox.android.ui.form

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.xenobox.android.ui.ContinuousCorners
import io.xenobox.android.ui.SettingSwitch

/**
 * Generic renderer for a [FormSchema]: renders every visible section and
 * field into the given value map. Visibility conditions and dynamic labels
 * are re-evaluated on every value change, mirroring the legacy preference
 * screens (e.g. the TLS sections follow the security field, the WebSocket
 * section follows the transport field).
 */
@Composable
internal fun BeanFormFields(
    schema: FormSchema,
    values: Map<String, String>,
    errors: Map<String, String>,
    onValueChange: (key: String, value: String) -> Unit,
) {
    schema.sections.forEach { section ->
        if (!section.isVisible(values)) return@forEach
        section.title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        section.fields.forEach { field ->
            if (field.isVisible(values)) {
                FormFieldRow(field, values, errors[field.key]) { onValueChange(field.key, it) }
            }
        }
    }
}

@Composable
private fun FormFieldRow(
    field: FormField,
    values: Map<String, String>,
    error: String?,
    onChange: (String) -> Unit,
) {
    val value = values[field.key].orEmpty()
    when (field.type) {
        FormFieldType.Switch -> {
            SettingSwitch(field.labelFor(values), null, value == "true") { onChange(it.toString()) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        FormFieldType.Menu -> MenuField(field, values, value, error, onChange)

        FormFieldType.Multiline -> OutlinedTextField(
            value, onChange, Modifier.fillMaxWidth(),
            label = { Text(field.labelFor(values)) },
            isError = error != null,
            supportingText = error?.let { message -> { Text(message) } },
            minLines = 3,
        )

        else -> OutlinedTextField(
            value, onChange, Modifier.fillMaxWidth(),
            label = { Text(field.labelFor(values)) },
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { message -> { Text(message) } },
            visualTransformation = if (field.type == FormFieldType.Password) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            keyboardOptions = if (field.type == FormFieldType.Number) {
                KeyboardOptions(keyboardType = KeyboardType.Number)
            } else {
                KeyboardOptions.Default
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MenuField(
    field: FormField,
    values: Map<String, String>,
    value: String,
    error: String?,
    onChange: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    // A stored value that is not part of the option list (e.g. a cipher from
    // an imported link) stays selectable instead of being silently dropped.
    val options = if (field.options.any { it.value == value }) {
        field.options
    } else {
        field.options + FormOption(value)
    }
    val selectedLabel = options.firstOrNull { it.value == value }?.label ?: value
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(field.labelFor(values)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            isError = error != null,
            supportingText = error?.let { message -> { Text(message) } },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        onChange(option.value)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

/**
 * Edit dialog driven by a [FormSchema], a drop-in replacement for the
 * reflection based `ManualDialog` for the protocols that have a schema.
 * [initialValues] comes from [FormSchema.createValues] (new profile) or
 * [FormSchema.editValues] (existing profile); [save] receives the bean value
 * map produced by [FormSchema.beanValues], ready for
 * `ManualProtocol.make` via the existing save paths.
 *
 * [stateKey] distinguishes successive editing sessions of the same protocol
 * (e.g. the profile id) so the form state is re-initialized per session.
 */
@Composable
internal fun SchemaFormDialog(
    schema: FormSchema,
    initialValues: Map<String, String>,
    dismiss: () -> Unit,
    stateKey: Any? = null,
    save: (Map<String, String>) -> Unit,
) {
    val values = remember(schema, stateKey) {
        mutableStateMapOf<String, String>().apply { putAll(initialValues) }
    }
    var errors by remember(schema, stateKey) { mutableStateOf<Map<String, String>>(emptyMap()) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(schema.title) },
        shape = ContinuousCorners(24.dp),
        text = {
            Column(
                Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BeanFormFields(schema, values, errors) { key, value ->
                    values[key] = value
                    if (errors.containsKey(key)) errors = errors - key
                }
                if (errors.isNotEmpty()) {
                    Text("请检查地址、端口和必填项。", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(shape = ContinuousCorners(18.dp), onClick = {
                val found = schema.validate(values)
                if (found.isNotEmpty()) {
                    errors = found
                } else {
                    val beanValues = schema.beanValues(values)
                    // The same dry run the reflection based dialog performs:
                    // ManualProtocol.make re-checks address/port and parses
                    // the numeric fields before anything is persisted.
                    if (runCatching { schema.protocol.make(beanValues, emptyList()) }.isSuccess) {
                        save(beanValues)
                        dismiss()
                    } else {
                        errors = mapOf("serverAddress" to "请检查地址、端口和必填项。")
                    }
                }
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(shape = ContinuousCorners(18.dp), onClick = dismiss) { Text("取消") }
        },
    )
}

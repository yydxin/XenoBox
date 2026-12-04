package io.xenobox.android.ui.form

import io.xenobox.android.data.ManualField
import io.xenobox.android.data.ManualProtocol

/**
 * Declarative form engine for profile editing.
 *
 * A [FormSchema] describes the edit form of one protocol: sections of fields,
 * each field keyed by the *bean field name* it binds to. The value map passed
 * around is the same `Map<String, String>` the previous reflection based form
 * used, so saving still goes through [ManualProtocol.make], which writes the
 * values back into the original bean class. No new storage format is
 * introduced; the bean (and therefore ConfigBuilder) sees exactly the same
 * data as before.
 *
 * Fields a schema does not declare are never touched: when editing they keep
 * the value already stored on the bean, when creating they keep the bean's
 * default value.
 */
enum class FormFieldType {
    /** Single line free text. */
    Text,

    /** Single line text rendered with a password visual transformation. */
    Password,

    /** Integer text; blank means "leave unset" (the bean default applies). */
    Number,

    /** Boolean switch; values are the strings "true" / "false". */
    Switch,

    /** One of [FormField.options]; values outside the list are preserved. */
    Menu,

    /** Multi line free text (certificates, JSON overrides). */
    Multiline,
}

data class FormOption(val value: String, val label: String = value)

class FormField(
    val key: String,
    val label: String,
    val type: FormFieldType,
    val defaultValue: String = "",
    val options: List<FormOption> = emptyList(),
    val required: Boolean = false,
    /** Only for [FormFieldType.Number]: inclusive range checked on save. */
    val intRange: IntRange? = null,
    /** Label that depends on other field values (e.g. host/path per network). */
    val dynamicLabel: ((Map<String, String>) -> String)? = null,
    /** The field is only rendered while this holds for the current values. */
    val visibleWhen: (Map<String, String>) -> Boolean = { true },
) {
    fun labelFor(values: Map<String, String>): String = dynamicLabel?.invoke(values) ?: label

    fun isVisible(values: Map<String, String>): Boolean = visibleWhen(values)

    /**
     * Returns an error message for the current value, or null when valid.
     * Hidden fields never block saving; their values are written back as-is,
     * mirroring the legacy preference screens.
     */
    fun validate(values: Map<String, String>): String? {
        if (!isVisible(values)) return null
        val value = values[key].orEmpty()
        if (required && value.isBlank()) return "必填"
        if (type == FormFieldType.Number && value.isNotBlank()) {
            val parsed = value.trim().toIntOrNull() ?: return "必须是整数"
            if (intRange != null && parsed !in intRange) return "范围 ${intRange.first} – ${intRange.last}"
        }
        return null
    }
}

class FormSection(
    val title: String?,
    val fields: List<FormField>,
    val visibleWhen: (Map<String, String>) -> Boolean = { true },
) {
    fun isVisible(values: Map<String, String>): Boolean =
        visibleWhen(values) && fields.any { it.isVisible(values) }
}

class FormSchema(
    val protocol: ManualProtocol,
    val title: String,
    val sections: List<FormSection>,
    /**
     * Expands raw bean values into form values before the form is shown.
     * Used by Shadowsocks to split the single `plugin` bean field into the
     * `pluginName` / `pluginConfig` pair the legacy screen edits.
     */
    val readTransform: (MutableMap<String, String>) -> Unit = {},
    /** Inverse of [readTransform], applied to the form values before saving. */
    val writeTransform: (MutableMap<String, String>) -> Unit = {},
) {
    val fields: List<FormField> = sections.flatMap { it.fields }

    /** Initial form state for a newly created profile (bean defaults). */
    fun createValues(): Map<String, String> =
        initialState(protocol.form().associate { it.id to it.initial })

    /** Initial form state for an existing profile, from its reflected fields. */
    fun editValues(fields: List<ManualField>): Map<String, String> =
        initialState(fields.associate { it.id to it.initial })

    private fun initialState(source: Map<String, String>): Map<String, String> {
        val expanded = source.toMutableMap()
        readTransform(expanded)
        return fields.associate { field -> field.key to (expanded[field.key] ?: field.defaultValue) }
    }

    /** Values handed to [ManualProtocol.make] when the form is saved. */
    fun beanValues(state: Map<String, String>): Map<String, String> {
        val out = state.toMutableMap()
        writeTransform(out)
        return out
    }

    /** Field key -> error message, for every invalid visible field. */
    fun validate(values: Map<String, String>): Map<String, String> =
        fields.mapNotNull { field -> field.validate(values)?.let { field.key to it } }.toMap()
}

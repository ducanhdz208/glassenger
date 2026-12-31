package io.github.ducanhdz208.glassenger.core

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Immutable
@Serializable
data class NativeStep(
    val kind: String,
    val stepId: String = "",
    val instructions: String = "",
    val canCancel: Boolean = false,
    val fields: List<NativeField> = emptyList(),
    val image: String = "",
    val error: String = "",
    val userId: String = "",
    val cookies: String = "",
)

@Immutable
@Serializable
data class NativeField(
    val id: String,
    val name: String = "",
    val type: String = "",
    val placeholder: String = "",
    val default: String = "",
    val options: List<NativeOption> = emptyList(),
)

@Immutable
@Serializable
data class NativeOption(
    val value: String,
    val label: String = "",
)

/** Parses native sign-in steps from the Go engine and encodes user answers. */
object NativeSteps {
    private val json = Json { ignoreUnknownKeys = true }
    private val mapSerializer = MapSerializer(String.serializer(), String.serializer())

    fun parse(raw: String): NativeStep =
        runCatching { json.decodeFromString(NativeStep.serializer(), raw) }
            .getOrElse { NativeStep("error", error = "Unexpected login response") }

    fun initialValues(step: NativeStep): Map<String, String> =
        step.fields.associate { field ->
            val start = when {
                field.default.isNotEmpty() -> field.default
                field.type == "select" -> field.options.firstOrNull()?.value.orEmpty()
                else -> ""
            }
            field.id to start
        }

    fun canSubmit(step: NativeStep, values: Map<String, String>): Boolean =
        step.fields.isNotEmpty() && step.fields.all { field ->
            val v = values[field.id].orEmpty()
            if (field.type == "password") v.isNotEmpty() else v.isNotBlank()
        }

    fun encodeInput(fields: List<NativeField>, values: Map<String, String>): String {
        val cleaned = LinkedHashMap<String, String>()
        for (field in fields) {
            val raw = values[field.id].orEmpty()
            cleaned[field.id] = if (field.type == "password") raw else raw.trim()
        }
        return json.encodeToString(mapSerializer, cleaned)
    }
}

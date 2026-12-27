package dev.whatsleft.probe

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The format of a reply: what the model is asked for, and what the reply is checked against. */
sealed interface Shape {
    /** As JSON Schema, in plain maps and lists. */
    fun schema(): Map<String, Any>

    /** What is wrong with [value], or null when it fits. */
    fun problemWith(value: JsonElement, path: String = "reply"): String?
}

data class Text(val about: String) : Shape {
    override fun schema() = mapOf("type" to "string", "description" to about)

    override fun problemWith(value: JsonElement, path: String) = when {
        value !is JsonPrimitive || !value.isString -> "$path is not text"
        value.content.isBlank() -> "$path is empty"
        else -> null
    }
}

data class OneOf(val words: List<String>) : Shape {
    override fun schema() = mapOf("type" to "string", "enum" to words)

    override fun problemWith(value: JsonElement, path: String) =
        if (value is JsonPrimitive && value.isString && value.content in words) null else "$path is not on the list"
}

/** The API cannot enforce [size], so the prompt has to ask for it and the check catches the rest. */
data class ListOf(val item: Shape, val size: IntRange) : Shape {
    override fun schema() = mapOf("type" to "array", "items" to item.schema())

    override fun problemWith(value: JsonElement, path: String): String? {
        if (value !is JsonArray) return "$path is not a list"
        if (value.size !in size) return "$path has ${value.size} entries"
        return value.withIndex().firstNotNullOfOrNull { (index, entry) -> item.problemWith(entry, "$path[$index]") }
    }
}

data class Fields(val fields: Map<String, Shape>) : Shape {
    constructor(vararg fields: Pair<String, Shape>) : this(mapOf(*fields))

    override fun schema() = mapOf(
        "type" to "object",
        "properties" to fields.mapValues { it.value.schema() },
        "required" to fields.keys.toList(),
        "additionalProperties" to false,
    )

    override fun problemWith(value: JsonElement, path: String): String? {
        if (value !is JsonObject) return "$path is not an object"
        (value.keys - fields.keys).firstOrNull()?.let { return "$path has an extra field" }
        return fields.firstNotNullOfOrNull { (name, shape) ->
            value[name]?.let { shape.problemWith(it, "$path.$name") } ?: if (name in value) null else "$path.$name is missing"
        }
    }
}

/** What is wrong with a reply, or null when it is valid JSON that fits. */
fun Shape.problemWith(text: String): String? =
    try {
        problemWith(Json.parseToJsonElement(text))
    } catch (_: SerializationException) {
        "not valid JSON"
    }

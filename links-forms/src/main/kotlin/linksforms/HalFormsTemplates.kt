package linksforms

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode

/** The media type HAL-FORMS names itself by: https://rwcbook.github.io/hal-forms/. */
const val HAL_FORMS = "application/prs.hal-forms+json"

/**
 * A form as a HAL-FORMS template: its method, target and content type, the schema's title, and one flat
 * property for each top-level field of its schema.
 *
 * - `required` from the schema's `required`; `minLength`, `maxLength`; `min` and `max` from `minimum` and
 *   `maximum`; `regex` from `pattern`; `options`, inline, from `enum`; `prompt` from the field's `title`, else
 *   its `description`.
 * - `type`: `text` for a string, or `email`, `date`, `datetime-local` or `url` by its `format`; `number` for a
 *   number; `checkbox` for a boolean.
 *
 * A body with a nested object, an array, or a pointer can't be said in flat properties. It gets no template,
 * rather than one that would send an incomplete body.
 */
enum class LoneTemplate {
    /** By its act's rel, as several templates are, so a client can tell which act it is. */
    REL,

    /** As `default`, as the HAL-FORMS spec says a lone template SHOULD be named. */
    DEFAULT,
    ;

    /** [templates], keyed as this says when there is only one. */
    fun keyed(templates: ObjectNode): ObjectNode =
        if (this == DEFAULT && templates.size() == 1) {
            templates.objectNode().set(DEFAULT_KEY, templates.elements().next())
        } else {
            templates
        }

    private companion object {
        const val DEFAULT_KEY = "default"
    }
}

object HalFormsTemplates {
    fun of(form: ObjectNode): ObjectNode? {
        val schema = form.path("schema")
        val fields = schema.path("properties").properties().map { (name, field) -> property(name, field, schema) }
        if (COMPOSED.any(schema::has) || fields.any { it == null }) return null
        return MAPPER.createObjectNode().apply {
            schema.path("title").textValue()?.let { put("title", it) }
            put("method", form.path("method").asText())
            put("target", form.at("/_links/target/href").asText())
            form.path("contentType").textValue()?.let { put("contentType", it) }
            putArray("properties").addAll(fields.filterNotNull())
        }
    }

    private fun property(name: String, field: JsonNode, schema: JsonNode): ObjectNode? {
        val type = inputType(field) ?: return null
        return MAPPER.createObjectNode().apply {
            put("name", name)
            put("type", type)
            if (schema.path("required").any { it.asText() == name }) put("required", true)
            (field.path("title").textValue() ?: field.path("description").textValue())?.let { put("prompt", it) }
            ATTRIBUTES.forEach { (keyword, attribute) -> field.get(keyword)?.let { set<JsonNode>(attribute, it) } }
            field.get("enum")?.let { putObject("options").set<JsonNode>("inline", it) }
        }
    }

    /** The HAL-FORMS type of a flat field, or null when the field nests. */
    private fun inputType(field: JsonNode): String? {
        if (NESTING.any(field::has)) return null
        val type = field.path("type").let { declared ->
            if (declared.isArray) declared.map { it.asText() }.singleOrNull { it != "null" } else declared.textValue()
        }
        return when (type) {
            "string" -> FORMATS[field.path("format").textValue()] ?: "text"
            "number", "integer" -> "number"
            "boolean" -> "checkbox"
            else -> null
        }
    }

    /** A body made of other schemas, which flat properties can't say. */
    private val COMPOSED = listOf("\$ref", "allOf", "anyOf", "oneOf", "items")

    /** A field holding more than one value, which a flat property can't say. */
    private val NESTING = COMPOSED + "properties"
    private val FORMATS = mapOf("email" to "email", "date" to "date", "date-time" to "datetime-local", "uri" to "url")
    private val ATTRIBUTES = mapOf(
        "minLength" to "minLength",
        "maxLength" to "maxLength",
        "minimum" to "min",
        "maximum" to "max",
        "pattern" to "regex",
    )
    private val MAPPER = ObjectMapper()
}

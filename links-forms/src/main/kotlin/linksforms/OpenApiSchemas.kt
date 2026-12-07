package linksforms

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.databind.node.TextNode

/**
 * A form's schema from an OpenAPI document the service already publishes, such as springdoc's: the schema
 * of the act's request body, as the document says it, made to stand alone in the draft upstream HAL Schema
 * Forms names (2019-09).
 *
 * - The act is found by its method and its path pattern, the text the controller maps.
 * - The operation's summary becomes the schema's `title`, its description the schema's `description`.
 * - Every type the body reaches goes in the schema's own `$defs`, and its pointers point there. No pointer
 *   leaves the schema.
 * - OpenAPI 3.0's words become JSON Schema's: `nullable` adds `"null"` to `type`, `example` becomes
 *   `examples`, a boolean `exclusiveMinimum` becomes the bound it qualifies. 3.1's `prefixItems` becomes the
 *   array form of `items`. `xml`, `externalDocs` and `discriminator` are dropped.
 *
 * An act that reads no body, listed with a summary or a description, has an empty object as its schema, titled
 * and described as the document says. An act the document doesn't list, lists with neither, or lists with no
 * body when it reads one, has no schema here: null.
 *
 * The document is read the first time a form asks for it, then kept.
 */
class OpenApiSchemas(document: () -> String) : (Operation) -> ObjectNode? {
    private val read: JsonNode? by lazy { runCatching { MAPPER.readTree(document()) }.getOrNull() }

    override fun invoke(operation: Operation): ObjectNode? {
        val act = operation.pattern?.let { read?.path("paths")?.path(it)?.path(operation.method.lowercase()) }
            ?.takeIf { it.isObject } ?: return null
        val content = act.path("requestBody").path("content")
        val body = content.path(operation.contentType ?: JSON).takeIf { it.isObject }
            ?: content.elements().asSequence().firstOrNull()
        val schema = body?.path("schema") as? ObjectNode
        return when {
            schema != null -> standingAlone(schema, act)
            operation.body == null -> noBody(act)
            else -> null
        }
    }

    /** The schema of a documented act that reads no body: an empty object, as the document titles it. */
    private fun noBody(act: JsonNode): ObjectNode? {
        val title = act.path("summary").textValue()
        val description = act.path("description").textValue()
        if (title == null && description == null) return null
        return MAPPER.createObjectNode().apply {
            put(SCHEMA, DRAFT)
            title?.let { put("title", it) }
            description?.let { put("description", it) }
            put("type", "object")
            put("additionalProperties", false)
        }
    }

    private fun standingAlone(body: ObjectNode, act: JsonNode): ObjectNode {
        val components = read?.path("components")?.path("schemas") ?: MAPPER.createObjectNode()
        val top = body.get(REF)?.asText()?.let { components.path(it.removePrefix(COMPONENTS)) as? ObjectNode } ?: body
        val reached = linkedMapOf<String, JsonNode>()
        reach(top, components, reached)
        val title = act.path("summary").textValue()
        val description = act.path("description").textValue()
        return MAPPER.createObjectNode().apply {
            put(SCHEMA, DRAFT)
            title?.let { put("title", it) }
            description?.let { put("description", it) }
            (schema(top) as ObjectNode).properties()
                .filterNot { (key, _) -> key == "title" && title != null }
                .filterNot { (key, _) -> key == "description" && description != null }
                .forEach { (key, value) -> set<JsonNode>(key, value) }
            if (reached.isNotEmpty()) {
                val defs = putObject(DEFS_KEY)
                reached.forEach { (name, type) -> defs.set<JsonNode>(name, schema(type)) }
            }
        }
    }

    /** Every type [node] points to in [components], and every type those point to, into [reached]. */
    private fun reach(node: JsonNode, components: JsonNode, reached: MutableMap<String, JsonNode>) {
        node.get(REF)?.textValue()?.takeIf { it.startsWith(COMPONENTS) }?.removePrefix(COMPONENTS)?.let { name ->
            val type = components.get(name)
            if (type != null && name !in reached) {
                reached[name] = type
                reach(type, components, reached)
            }
        }
        node.elements().forEach { reach(it, components, reached) }
    }

    /** [node] as a JSON Schema 2019-09 schema, with its pointers into `$defs`. */
    private fun schema(node: JsonNode): JsonNode {
        if (node !is ObjectNode) return node.deepCopy()
        val out = MAPPER.createObjectNode()
        node.properties().filterNot { it.key in DROPPED }
            .forEach { (key, value) -> out.set<JsonNode>(key, keyword(key, value)) }
        tuples(out)
        node.get("example")?.takeUnless { out.has("examples") }?.let { out.putArray("examples").add(it.deepCopy()) }
        exclusive(out, "minimum", "exclusiveMinimum")
        exclusive(out, "maximum", "exclusiveMaximum")
        return if (node.get("nullable")?.booleanValue() == true) nullable(out) else out
    }

    private fun keyword(key: String, value: JsonNode): JsonNode = when {
        key == REF -> TextNode(value.asText().replace(COMPONENTS, DEFS))
        key in NAMED && value is ObjectNode -> MAPPER.createObjectNode().also { named ->
            value.properties().forEach { (name, schema) -> named.set<JsonNode>(name, schema(schema)) }
        }
        key in MANY && value.isArray -> MAPPER.createArrayNode().also { many -> value.forEach { many.add(schema(it)) } }
        key in ONE -> schema(value)
        else -> value.deepCopy()
    }

    /** 3.1's tuple, `prefixItems`, is 2019-09's array of `items`; what may follow the tuple is `additionalItems`. */
    private fun tuples(out: ObjectNode) {
        val prefix = out.remove("prefixItems") ?: return
        out.remove("items")?.let { out.set<JsonNode>("additionalItems", it) }
        out.set<JsonNode>("items", prefix)
    }

    /** 3.0's `exclusiveMinimum: true` beside `minimum` is 2019-09's `exclusiveMinimum` with the bound's value. */
    private fun exclusive(out: ObjectNode, bound: String, flag: String) {
        val value = out.get(flag)?.takeIf { it.isBoolean } ?: return
        out.remove(flag)
        if (value.booleanValue()) out.remove(bound)?.let { out.set<JsonNode>(flag, it) }
    }

    /** 3.0's `nullable: true`: null is a value too. */
    private fun nullable(out: ObjectNode): ObjectNode {
        val type = out.get("type")
        return when {
            type == null -> MAPPER.createObjectNode().apply {
                putArray("anyOf").add(out).addObject().put("type", "null")
            }
            type is ArrayNode -> out.apply { if (type.none { it.asText() == "null" }) type.add("null") }
            else -> out.apply { putArray("type").add(type.asText()).add("null") }
        }
    }

    private companion object {
        const val REF = "\$ref"
        const val SCHEMA = "\$schema"
        const val DEFS_KEY = "\$defs"
        const val COMPONENTS = "#/components/schemas/"
        const val DEFS = "#/\$defs/"
        const val DRAFT = "https://json-schema.org/draft/2019-09/schema"
        const val JSON = "application/json"
        val NAMED = setOf("properties", "patternProperties", "dependentSchemas", DEFS_KEY, "definitions")
        val MANY = setOf("allOf", "anyOf", "oneOf", "items", "prefixItems")
        val ONE = setOf(
            "items", "additionalProperties", "additionalItems", "not", "contains", "propertyNames",
            "if", "then", "else", "unevaluatedProperties", "unevaluatedItems",
        )
        val DROPPED = setOf("xml", "externalDocs", "discriminator", "nullable", "example")
        val MAPPER = ObjectMapper()
    }
}

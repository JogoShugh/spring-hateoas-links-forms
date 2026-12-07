package linksforms

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import java.lang.reflect.Type

/** The profile upstream HAL Schema Forms names itself by: https://github.com/jbadeau/hal-schema-forms. */
const val HAL_SCHEMA_FORMS = "https://github.com/jbadeau/hal-schema-forms"

/**
 * An act a service answers at a path: its method, the type of the body it reads, that body's media type,
 * whether the service keeps it out of forms, and the path pattern its handler is mapped to.
 */
class Operation(
    val method: String,
    val body: Type? = null,
    val contentType: String? = null,
    val noForm: Boolean = false,
    val pattern: String? = null,
)

/** The acts a service answers at a path of its own, each method once. */
fun interface Operations {
    fun at(path: String): List<Operation>
}

/**
 * Writes a form beside each link of a HAL document that leads to an act, after upstream HAL Schema
 * Forms. Which links a resource carries is the service's own decision, made from its state; this
 * adds only how to follow each one: its method, its target and the schema of what to send.
 *
 * A link leads to an act when its target, on this service, answers one unsafe method and no GET. A
 * target that answers more is the service's to settle: [methods] names the method a rel means.
 *
 * A link whose rel is in [excludedRels], or whose act the service keeps out ([Operation.noForm]), gets
 * no form. The link itself stays.
 *
 * A form's schema is the one [schemas] gives for its act: an OpenAPI document's, such as springdoc's, or one
 * generated from the type of the body it reads. An act [schemas] gives none for reads no body, and its schema
 * is an empty object.
 */
class LinksForms(
    private val operations: Operations,
    private val schemas: (Operation) -> ObjectNode?,
    private val methods: Map<String, String> = emptyMap(),
    val profile: String = HAL_SCHEMA_FORMS,
    private val excludedRels: Set<String> = emptySet(),
    private val mediaTypes: (mediaType: String, method: String, path: String) -> Boolean =
        { mediaType, _, _ -> mediaType == HAL_JSON },
) {
    /** The `Link` header value that names the profile. */
    val profileLink: String get() = "<$profile>; rel=\"profile\""

    /**
     * Whether an answer of [contentType], to a [method] request for [path] within the service, may get forms,
     * as [mediaTypes] says for its type and subtype: by default, only an answer that says it is HAL.
     */
    fun takes(contentType: String, method: String, path: String): Boolean =
        mediaTypes(contentType.substringBefore(';').trim().lowercase(), method, path)

    /** [contentType] with the profile as its profile parameter, in place of any it had. */
    fun contentType(contentType: String): String =
        (contentType.split(';').filterNot { it.trim().startsWith("profile=") } + "profile=\"$profile\"")
            .joinToString(";") { it.trim() }

    /** The document with its forms and its profile link, or null when [bytes] are no HAL document. */
    fun rewrite(bytes: ByteArray, here: Here): ByteArray? {
        val document = hal(bytes) ?: return null
        addForms(document, here)
        val links = document["_links"] as ObjectNode
        if (!links.has("profile")) links.putObject("profile").put("href", profile)
        return MAPPER.writeValueAsBytes(document)
    }

    /**
     * The document as HAL-FORMS: a template for each link at its top that leads to an act, keyed by rel. Null
     * when [bytes] are no HAL document, or one that already has templates, which is left as the service wrote it.
     * HAL-FORMS places templates at the top only, and requires them, so a resource with no act has none in an
     * empty `_templates`. A lone template is keyed as [lone] says.
     */
    fun templates(bytes: ByteArray, here: Here, lone: LoneTemplate = LoneTemplate.REL): ByteArray? {
        val document = hal(bytes)?.takeUnless { it.has(TEMPLATES) } ?: return null
        val templates = MAPPER.createObjectNode()
        document["_links"].properties().forEach { (rel, link) ->
            form(rel, link, here)?.let(HalFormsTemplates::of)?.let { templates.set<JsonNode>(rel, it) }
        }
        document.set<JsonNode>(TEMPLATES, lone.keyed(templates))
        return MAPPER.writeValueAsBytes(document)
    }

    private fun hal(bytes: ByteArray): ObjectNode? =
        (runCatching { MAPPER.readTree(bytes) }.getOrNull() as? ObjectNode)?.takeIf { it["_links"] is ObjectNode }

    private fun addForms(resource: ObjectNode, here: Here) {
        val forms = MAPPER.createObjectNode()
        (resource["_links"] as? ObjectNode)?.properties()?.forEach { (rel, link) ->
            form(rel, link, here)?.let { forms.set<JsonNode>(rel, it) }
        }
        if (!forms.isEmpty) resource.set<JsonNode>("_forms", forms)
        resource["_embedded"]?.forEach { embedded ->
            val items = if (embedded.isArray) embedded.toList() else listOf(embedded)
            items.filterIsInstance<ObjectNode>().forEach { addForms(it, here) }
        }
    }

    private fun form(rel: String, link: JsonNode, here: Here): ObjectNode? {
        if (rel in excludedRels) return null
        val href = link.path("href").textValue()
        val path = href?.takeUnless { link.path("templated").asBoolean() }?.let(here::pathOf)
        return path?.let { chosen(rel, operations.at(it)) }?.takeUnless { it.noForm }?.let { formOf(it, href) }
    }

    /** The act a link means: the method a setting names for its rel, else its target's one unsafe act, with no GET. */
    private fun chosen(rel: String, offered: List<Operation>): Operation? {
        val named = methods[rel]
        return if (named != null) {
            offered.firstOrNull { it.method.equals(named, ignoreCase = true) }
        } else {
            offered.singleOrNull { it.method in UNSAFE }?.takeIf { offered.none { other -> other.method == "GET" } }
        }
    }

    private fun formOf(operation: Operation, href: String?): ObjectNode = MAPPER.createObjectNode().apply {
        putObject("_links").putObject("target").put("href", href)
        put("method", operation.method)
        if (operation.method in WITH_BODY) put("contentType", operation.contentType ?: JSON)
        set<JsonNode>("schema", schemas(operation) ?: noBody())
    }

    /** The schema of an act that reads no body: an object with nothing in it. */
    private fun noBody(): ObjectNode = MAPPER.createObjectNode().apply {
        put("type", "object")
        put("additionalProperties", false)
    }

    private companion object {
        val UNSAFE = setOf("POST", "PUT", "PATCH", "DELETE")
        val WITH_BODY = setOf("POST", "PUT", "PATCH")
        const val JSON = "application/json"
        const val HAL_JSON = "application/hal+json"
        const val TEMPLATES = "_templates"

        /** Numbers come back as they were sent: no decimal is rounded through a double. */
        val MAPPER: ObjectMapper = ObjectMapper()
            .setNodeFactory(JsonNodeFactory.withExactBigDecimals(true))
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
    }
}

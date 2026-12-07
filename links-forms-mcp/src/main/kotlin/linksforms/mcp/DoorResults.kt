package linksforms.mcp

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import io.github.optimumcode.json.schema.JsonSchema
import io.github.optimumcode.json.schema.ValidationError
import kotlinx.serialization.json.Json

/**
 * A resource as the door shows it, in a fixed shape: the resource's address and state, the acts it offers now
 * that MCP may perform, its links, and what it embeds. State is the resource's own members: no `_links`,
 * `_forms`, `_templates` or `_embedded`.
 */
internal class DoorResults(private val keptOut: (method: String, path: String, rel: String) -> Boolean) {
    fun of(caller: Caller, address: String, document: JsonNode): ObjectNode = MAPPER.createObjectNode().apply {
        putObject("resource").put("address", address).set<JsonNode>("state", state(document))
        set<JsonNode>("acts", acts(caller, document))
        set<JsonNode>("links", links(document))
        set<JsonNode>("embedded", embedded(document))
    }

    /** A resource an act removed: its address, and nothing left to do. */
    fun gone(address: String): ObjectNode =
        of(Caller(java.net.URI(address), "", emptyMap()), address, MAPPER.createObjectNode())

    private fun state(document: JsonNode): ObjectNode =
        (document.deepCopy<JsonNode>() as? ObjectNode ?: MAPPER.createObjectNode()).apply { remove(CONTROLS) }

    private fun acts(caller: Caller, document: JsonNode): ArrayNode = MAPPER.createArrayNode().apply {
        document.path("_forms").properties().forEach { (rel, form) ->
            val target = form.at("/_links/target/href").asText()
            val method = form.path("method").asText()
            val path = caller.here.pathOf(target)
            if (path != null && !keptOut(method, path, rel)) add(act(rel, method, target, form))
        }
    }

    private fun act(rel: String, method: String, target: String, form: JsonNode): ObjectNode =
        MAPPER.createObjectNode().apply {
            put("name", rel)
            form.at("/schema/title").textValue()?.let { put("title", it) }
            form.at("/schema/description").textValue()?.let { put("description", it) }
            put("method", method)
            put("target", target)
            form.path("contentType").textValue()?.let { put("contentType", it) }
            set<JsonNode>("schema", form.path("schema"))
        }

    private fun links(document: JsonNode): ArrayNode = MAPPER.createArrayNode().apply {
        document.path("_links").properties().filterNot { it.key in OWN }.forEach { (rel, value) ->
            (if (value.isArray) value.toList() else listOf(value)).forEach { link ->
                addObject().put("rel", rel).also { entry ->
                    link.path("title").textValue()?.let { entry.put("title", it) }
                    entry.put("address", link.path("href").asText())
                }
            }
        }
    }

    private fun embedded(document: JsonNode): ArrayNode = MAPPER.createArrayNode().apply {
        document.path("_embedded").properties().forEach { (rel, value) ->
            (if (value.isArray) value.toList() else listOf(value)).forEach { item ->
                addObject().put("rel", rel).also { entry ->
                    item.at("/_links/self/title").textValue()?.let { entry.put("title", it) }
                    entry.put("address", item.at("/_links/self/href").asText())
                    entry.set<JsonNode>("state", state(item))
                }
            }
        }
    }

    private companion object {
        val CONTROLS = listOf("_links", "_forms", "_templates", "_embedded")
        val OWN = setOf("self", "profile")
        val MAPPER = ObjectMapper()
    }
}

/** Whether fields fit an act's schema, checked as a client checks them, each problem said with where it is. */
internal class FieldCheck {
    fun violations(schema: JsonNode, given: JsonNode): List<String> {
        val errors = mutableListOf<ValidationError>()
        JsonSchema.fromDefinition(schema.toString()).validate(Json.parseToJsonElement(given.toString()), errors::add)
        return errors.map { "${it.objectPath} ${it.message}".trim() }
    }
}

/** What became of an act the door sent, by the service's status, in a fixed set of outcome kinds. */
internal object Outcomes {
    fun of(act: String, status: Int, body: String): Pair<String, String> {
        val kind = when (status) {
            in SUCCESS -> "acted"
            CONFLICT -> "not-offered"
            BAD_REQUEST, UNPROCESSABLE -> "invalid-input"
            UNAUTHORIZED -> "not-authenticated"
            FORBIDDEN -> "forbidden"
            else -> "failed"
        }
        val reason = runCatching { MAPPER.readTree(body) }.getOrNull()
            ?.let { it.path("detail").textValue() ?: it.path("title").textValue() }
        val refused = "$act was refused ($status)" + reason?.let { ": $it" }.orEmpty()
        return kind to if (status in SUCCESS) "$act was done." else refused
    }

    private const val OK = 200
    private const val LAST_SUCCESS = 299
    private val SUCCESS = OK..LAST_SUCCESS
    private const val BAD_REQUEST = 400
    private const val UNAUTHORIZED = 401
    private const val FORBIDDEN = 403
    private const val CONFLICT = 409
    private const val UNPROCESSABLE = 422
    private val MAPPER = ObjectMapper()
}

package linksforms.mcp

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import linksforms.Here
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse.BodyHandlers

/**
 * Who called the door, and where: the service's own origin and context path, as the MCP request reached it, and
 * the headers that say who the caller is. Every request the door sends carries them, so the service's own
 * security decides, as it would for that caller over HTTP.
 */
class Caller(val origin: URI, val contextPath: String, val headers: Map<String, String>) {
    val here: Here get() = Here(origin, contextPath)

    /** [resource] as an address on this service; a tool refusal when it points at another one. */
    fun address(resource: String): URI {
        val written = if (resource.startsWith("/")) contextPath + resource else resource
        val resolved = runCatching { origin.resolve(written) }.getOrNull()
        return resolved?.takeIf { here.pathOf(it.toString()) != null }
            ?: throw Refused("$resource is not on this service.")
    }
}

/** What a tool answers: the result as JSON, and whether the tool refused the call outright. */
class Answer(val json: String, val refused: Boolean = false)

/** A call the door refuses outright: an address on another service, or a resource the service won't give. */
class Refused(message: String) : RuntimeException(message)

/**
 * The MCP door: look and act, over the links and forms links-forms writes. look reads a
 * resource as an HTTP client asking for forms would. act looks first, and sends only an act the resource offers
 * now, with fields its schema accepts; the method and the target come from the form.
 *
 * [keptOut] says which acts MCP may not perform: by method, path within the service, and rel.
 */
class McpDoor(
    private val profile: String,
    private val entry: String,
    keptOut: (method: String, path: String, rel: String) -> Boolean,
    private val http: HttpClient = HttpClient.newHttpClient(),
) {
    private val results = DoorResults(keptOut)
    private val fields = FieldCheck()

    fun look(caller: Caller, resource: String?): Answer = answered {
        read(caller, caller.address(resource ?: entry).toString()).toString()
    }

    fun act(caller: Caller, resource: String, act: String, given: JsonNode): Answer = answered {
        val address = caller.address(resource).toString()
        val looked = read(caller, address)
        val form = looked.path("acts").firstOrNull { it["name"].asText() == act }
        val violations = form?.let { fields.violations(it.path("schema"), given) }.orEmpty()
        when {
            form == null -> outcome(looked, REJECTED, "$act is not offered now. Nothing was sent.")
            violations.isNotEmpty() ->
                outcome(looked, REJECTED, "$act's fields don't fit its schema. Nothing was sent.", violations)
            else -> sent(caller, address, act, form, given)
        }.toString()
    }

    private fun answered(result: () -> String): Answer =
        try {
            Answer(result())
        } catch (refused: Refused) {
            Answer(refused.message.orEmpty(), refused = true)
        }

    /** The resource at [address] as the door shows it; a refusal when the service won't give it. */
    private fun read(caller: Caller, address: String): ObjectNode {
        val (status, body) = send(caller, HttpRequest.newBuilder(URI(address)).GET())
        if (status !in SUCCESS) throw Refused("$address was refused ($status): $body")
        return results.of(caller, address, MAPPER.readTree(body))
    }

    private fun sent(caller: Caller, address: String, act: String, form: JsonNode, given: JsonNode): ObjectNode {
        val request = HttpRequest.newBuilder(URI(form.path("target").asText()))
        val method = form.path("method").asText()
        if (form.has("contentType")) {
            request.header("Content-Type", form.path("contentType").asText())
            request.method(method, BodyPublishers.ofString(given.toString()))
        } else {
            request.method(method, BodyPublishers.noBody())
        }
        val (status, body) = send(caller, request)
        val answered = runCatching { MAPPER.readTree(body) }.getOrNull()?.takeIf { it.has("_links") }
        val now = if (status in SUCCESS && answered != null) {
            results.of(caller, answered.at("/_links/self/href").textValue() ?: address, answered)
        } else {
            runCatching { read(caller, address) }.getOrElse { results.gone(address) }
        }
        val (kind, said) = Outcomes.of(act, status, body)
        return outcome(now, kind, said)
    }

    private fun outcome(
        result: ObjectNode,
        kind: String,
        said: String,
        violations: List<String> = emptyList(),
    ): ObjectNode = result.apply {
        val outcome = putObject("outcome").put("kind", kind).put("message", said)
        if (violations.isNotEmpty()) outcome.putArray("violations").also { list -> violations.forEach(list::add) }
    }

    private fun send(caller: Caller, request: HttpRequest.Builder): Pair<Int, String> {
        request.header("Accept", HAL).header("Accept-Profile", "<$profile>")
        caller.headers.forEach { (name, value) -> request.header(name, value) }
        val response = http.send(request.build(), BodyHandlers.ofString())
        return response.statusCode() to response.body()
    }

    private companion object {
        const val HAL = "application/hal+json"
        const val REJECTED = "rejected-before-sending"
        const val OK = 200
        const val LAST_SUCCESS = 299
        val SUCCESS = OK..LAST_SUCCESS
        val MAPPER = ObjectMapper()
    }
}

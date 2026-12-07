package linksforms.mcp

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification
import io.modelcontextprotocol.spec.McpSchema
import jakarta.servlet.http.HttpServletRequest
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import java.net.URI

/**
 * The door's two tools, as MCP tools on Spring AI's MCP server over Spring MVC. A tool runs on the thread of the
 * MCP request that called it, so the caller is that request: its host, its context path, and the headers that
 * say who it is.
 */
class McpDoorTools(private val door: McpDoor, private val prefix: String) {
    fun tools(): List<SyncToolSpecification> = listOf(look(), act())

    private fun look(): SyncToolSpecification = tool(
        name = "look",
        title = "Look at a resource",
        description = "Reads a resource of this service: its state, the acts it offers now, its links and what it " +
            "embeds. With no resource, starts at the service's entry point.",
        properties = mapOf("resource" to RESOURCE),
        required = emptyList(),
        hints = McpSchema.ToolAnnotations("Look at a resource", true, false, true, false, false),
    ) { arguments -> door.look(caller(), arguments["resource"] as? String) }

    private fun act(): SyncToolSpecification = tool(
        name = "act",
        title = "Act on a resource",
        description = "Performs one of the acts a resource offers now, by the name look gave it, with the fields " +
            "its schema asks for. Looks first: an act not offered now, or fields its schema refuses, are refused " +
            "before anything is sent.",
        properties = mapOf(
            "resource" to RESOURCE,
            "act" to mapOf("type" to "string", "description" to "The act's name, exactly as look listed it."),
            "fields" to mapOf("type" to "object", "description" to "The body, as the act's schema asks for it."),
        ),
        required = listOf("resource", "act"),
        hints = McpSchema.ToolAnnotations("Act on a resource", false, true, false, false, false),
    ) { arguments ->
        val fields = MAPPER.valueToTree<JsonNode>(arguments["fields"] ?: emptyMap<String, Any>())
        door.act(caller(), arguments["resource"] as String, arguments["act"] as String, fields)
    }

    @Suppress("LongParameterList")
    private fun tool(
        name: String,
        title: String,
        description: String,
        properties: Map<String, Any>,
        required: List<String>,
        hints: McpSchema.ToolAnnotations,
        call: (Map<String, Any>) -> Answer,
    ): SyncToolSpecification = SyncToolSpecification.builder()
        .tool(
            McpSchema.Tool.builder().name(prefix.takeIf(String::isNotBlank)?.let { "${it}_$name" } ?: name)
                .title(title).description(description)
                .inputSchema(McpSchema.JsonSchema("object", properties, required, false, null, null))
                .annotations(hints)
                .build(),
        )
        .callHandler { _, request ->
            val answer = call(request.arguments().orEmpty())
            McpSchema.CallToolResult.builder().addTextContent(answer.json).isError(answer.refused).build()
        }
        .build()

    private fun caller(): Caller {
        val request = (RequestContextHolder.currentRequestAttributes() as ServletRequestAttributes).request
        val origin = URI(request.scheme, null, request.serverName, request.serverPort, "/", null, null)
        return Caller(origin, request.contextPath, identity(request))
    }

    private fun identity(request: HttpServletRequest): Map<String, String> =
        IDENTITY.mapNotNull { name -> request.getHeader(name)?.let { name to it } }.toMap()

    private companion object {
        val RESOURCE = mapOf("type" to "string", "description" to "An address on this service, as look gave it.")
        val IDENTITY = listOf("Authorization", "Cookie")
        val MAPPER = ObjectMapper()
    }
}

package linksforms.mcp

import io.modelcontextprotocol.client.McpClient
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification
import io.modelcontextprotocol.server.McpSyncServer
import io.modelcontextprotocol.server.McpSyncServerExchange
import io.modelcontextprotocol.spec.McpSchema
import linksforms.bdd.Services
import linksforms.workflow.mvc.MvcWorkflow
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

/**
 * Facts, not features: what a tool registered with Spring AI's MCP server (1.1, MCP SDK 0.18) sees of the call
 * that reached it, on Spring MVC over streamable HTTP. Each test prints what it found, for the plan.
 */
class McpFactsTest {
    @Configuration(proxyBeanMethods = false)
    class Probe {
        /** Added to the server Spring AI built: its tool list is a bean of its own, filled from tool callbacks. */
        @Bean
        fun whoamiAdded(server: McpSyncServer): Any = server.addTool(whoami()).let { "whoami" }

        private fun whoami(): SyncToolSpecification = SyncToolSpecification.builder()
            .tool(
                McpSchema.Tool.builder().name("whoami").description("What the tool sees of its caller")
                    .inputSchema(McpSchema.JsonSchema("object", emptyMap(), emptyList(), false, null, null))
                    .annotations(McpSchema.ToolAnnotations("Who am I", true, false, true, false, false))
                    .build(),
            )
            .callHandler { exchange, _ -> McpSchema.CallToolResult.builder().addTextContent(seen(exchange)).build() }
            .build()

        private fun seen(exchange: McpSyncServerExchange): String {
            val request = (RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes)?.request
            return listOf(
                "thread=${Thread.currentThread().name}",
                "context=${exchange.transportContext().javaClass.name}",
                "contextAuthorization=${exchange.transportContext().get("Authorization")}",
                "servletRequest=${request != null}",
                "servletAuthorization=${request?.getHeader("Authorization")}",
            ).joinToString(" ")
        }
    }

    @Test
    fun `what a tool sees of its caller, MVC, streamable HTTP`() {
        val properties: Map<String, Any> = mapOf(
            "server.port" to "0",
            "server.address" to Services.LOOPBACK,
            "spring.ai.mcp.server.protocol" to "STREAMABLE",
        )
        SpringApplicationBuilder(MvcWorkflow::class.java, Probe::class.java).web(WebApplicationType.SERVLET)
            .properties(properties).run().use { context ->
                val base = "http://${Services.LOOPBACK}:${context.environment.getProperty("local.server.port")}"
                val transport = HttpClientStreamableHttpTransport.builder(base)
                    .customizeRequest { it.header("Authorization", "Bearer dana") }
                    .build()
                McpClient.sync(transport).build().use { client ->
                    client.initialize()
                    val tools = client.listTools().tools()
                    println("FACT tools: ${tools.map { "${it.name()} ${it.annotations()}" }}")
                    val result = client.callTool(McpSchema.CallToolRequest("whoami", emptyMap()))
                    val text = (result.content().first() as McpSchema.TextContent).text()
                    println("FACT whoami: $text")
                    assertTrue(tools.any { it.name() == "whoami" }, "$tools")
                }
            }
    }
}

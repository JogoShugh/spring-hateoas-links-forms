package linksforms.mcp

import io.modelcontextprotocol.server.McpSyncServer
import linksforms.NoForm
import linksforms.NoMcp
import linksforms.autoconfigure.LinksFormsProperties
import linksforms.servlet.LinksFormsServletFilter
import linksforms.spring.ExcludedOperation
import linksforms.spring.HandlerOperations
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.http.server.PathContainer
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping

/** What a service may set for the MCP door, under `linksforms.mcp`. */
@ConfigurationProperties("linksforms.mcp")
class LinksFormsMcpProperties {
    /** Whether the door is open. Off until set to `true`. */
    var enabled: Boolean = false

    /** Where look starts when it is given no resource. */
    var entry: String = "/"

    /** A name in front of the tools' names, such as `workflow` for `workflow_look`, for agents on several services. */
    var prefix: String = ""

    /** Acts kept out of MCP, beside those marked `@NoMcp`. Their forms stay for HTTP clients. */
    var exclude: Exclude = Exclude()

    class Exclude {
        /** Rels whose acts MCP may not perform, such as `reassign`. */
        var rels: List<String> = emptyList()

        /** Operations MCP may not perform, each a method and a path pattern, such as `POST /runs/{id}/restart`. */
        var operations: List<String> = emptyList()
    }
}

/**
 * The MCP door on a Spring MVC service with Spring AI's MCP server: look and act, added to the server Spring AI
 * built. Only when `linksforms.mcp.enabled` is `true`.
 */
@AutoConfiguration
@ConditionalOnClass(name = ["io.modelcontextprotocol.server.McpSyncServer"])
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "linksforms.mcp", name = ["enabled"], havingValue = "true")
@EnableConfigurationProperties(LinksFormsMcpProperties::class, LinksFormsProperties::class)
class LinksFormsMcpAutoConfiguration {
    @Bean
    fun linksFormsMcpDoor(
        properties: LinksFormsMcpProperties,
        forms: LinksFormsProperties,
        server: ObjectProvider<McpSyncServer>,
        mappings: ObjectProvider<RequestMappingInfoHandlerMapping>,
    ): McpDoorTools {
        val operations = HandlerOperations({
            mappings.orderedStream().toList().flatMap(LinksFormsServletFilter::mappings)
        })
        val excluded = properties.exclude.operations.map(::ExcludedOperation)
        val rels = properties.exclude.rels.map(String::trim).toSet()
        val keptOut = { method: String, path: String, rel: String ->
            rel in rels ||
                excluded.any { it.matches(method, PathContainer.parsePath(path)) } ||
                KEPT_OUT.any { operations.marked(method, path, it) }
        }
        val tools = McpDoorTools(McpDoor(forms.profile, properties.entry, keptOut), properties.prefix)
        server.ifAvailable?.let { built -> tools.tools().forEach(built::addTool) }
        return tools
    }

    private companion object {
        val KEPT_OUT = listOf(NoMcp::class.java, NoForm::class.java)
    }
}

package linksforms.bdd

import linksforms.workflow.WorkflowStore
import linksforms.workflow.mvc.MvcWorkflow
import linksforms.workflow.webflux.WebFluxWorkflow
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.ConfigurableApplicationContext

/**
 * The workflow service, started once per stack and settings and kept for the rest of the run.
 * Each scenario gets it with its runs as they were at the start.
 */
object Services {
    private val started = mutableMapOf<String, Service>()

    /** The service the scenario running now started, for steps in other classes. */
    lateinit var current: Service
        private set

    fun of(stack: String, settings: Map<String, String>): Service =
        started.getOrPut("$stack $settings") { start(stack, settings) }.also(Service::reset).also { current = it }

    private fun start(stack: String, settings: Map<String, String>): Service {
        val (application, type) = when (stack) {
            "MVC" -> MvcWorkflow::class.java to WebApplicationType.SERVLET
            "WebFlux" -> WebFluxWorkflow::class.java to WebApplicationType.REACTIVE
            else -> error("no workflow service on $stack")
        }
        // One address for server and client. Bound to every address, a service could share its port with another
        // build's test server bound to 127.0.0.1 alone, and a client asking for "localhost" reached that one.
        val properties: Map<String, Any> = settings + mapOf(
            "server.port" to "0",
            "server.address" to LOOPBACK,
            "spring.main.banner-mode" to "off",
            // Spring AI's MCP server, where it is on the classpath, over streamable HTTP.
            "spring.ai.mcp.server.protocol" to "STREAMABLE",
        )
        return Service(SpringApplicationBuilder(application).web(type).properties(properties).run())
    }

    const val LOOPBACK = "127.0.0.1"
}

class Service(private val context: ConfigurableApplicationContext) {
    val base = "http://${Services.LOOPBACK}:${context.environment.getProperty("local.server.port")}"

    fun reset() = context.getBean(WorkflowStore::class.java).reset()
}

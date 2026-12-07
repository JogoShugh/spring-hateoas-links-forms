package org.springdoc.api

import linksforms.bdd.Services
import linksforms.workflow.mvc.MvcWorkflow
import linksforms.workflow.webflux.WebFluxWorkflow
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import java.util.Locale

/**
 * Facts, not features: how springdoc's document is read in process, on MVC and WebFlux, on the springdoc
 * line this module runs. springdoc's getOpenApi and writeJsonValue are protected, so this sits in their
 * package. Each test prints what it found, for the plan.
 */
class SpringdocFactsTest {
    private fun document(stack: String, settings: Map<String, String> = emptyMap()): String {
        val (application, type) = when (stack) {
            "MVC" -> MvcWorkflow::class.java to WebApplicationType.SERVLET
            else -> WebFluxWorkflow::class.java to WebApplicationType.REACTIVE
        }
        val properties: Map<String, Any> = settings + mapOf("server.port" to "0", "server.address" to Services.LOOPBACK)
        SpringApplicationBuilder(application).web(type).properties(properties).run().use { context ->
            val resources = context.getBeansOfType(AbstractOpenApiResource::class.java)
            println("FACT $stack $settings resources: ${resources.map { "${it.key}=${it.value.javaClass.name}" }}")
            val resource = resources.values.first()
            val json = String(resource.writeJsonValue(resource.getOpenApi(Locale.getDefault())))
            println("FACT $stack $settings document: ${json.take(DOCUMENT_SHOWN)}")
            return json
        }
    }

    @Test
    fun `MVC document, OpenAPI by default`() {
        val json = document("MVC")
        assertTrue(json.contains("/runs/{id}/escalation"), json)
    }

    @Test
    fun `MVC document, OpenAPI 3_1`() {
        val json = document("MVC", mapOf("springdoc.api-docs.version" to "openapi_3_1"))
        assertTrue(json.contains("\"openapi\":\"3.1.0\""), json)
    }

    @Test
    fun `WebFlux document, OpenAPI by default`() {
        val json = document("WebFlux")
        assertTrue(json.contains("/runs/{id}/escalation"), json)
    }

    @Test
    fun `WebFlux document, OpenAPI 3_0`() {
        val json = document("WebFlux", mapOf("springdoc.api-docs.version" to "openapi_3_0"))
        assertTrue(json.contains("\"openapi\":\"3.0.1\""), json)
    }

    @Test
    fun `escalate and comment, as springdoc writes them in each mode`() {
        for (version in listOf("openapi_3_0", "openapi_3_1")) {
            val json = document("MVC", mapOf("springdoc.api-docs.version" to version))
            val tree = com.fasterxml.jackson.databind.ObjectMapper().readTree(json)
            println("FACT $version escalation: ${tree.at("/paths/~1runs~1{id}~1escalation/post")}")
            println("FACT $version comments: ${tree.at("/paths/~1runs~1{id}~1comments/post/requestBody")}")
            println("FACT $version schemas: ${tree.at("/components/schemas")}")
            assertTrue(json.contains("Escalate"), json)
        }
    }

    @Test
    fun `MVC with groups`() {
        val groups = mapOf(
            "springdoc.group-configs[0].group" to "runs",
            "springdoc.group-configs[0].paths-to-match" to "/runs/**",
            "springdoc.group-configs[1].group" to "admin",
            "springdoc.group-configs[1].paths-to-match" to "/admin/**",
        )
        val properties: Map<String, Any> = groups + mapOf("server.port" to "0", "server.address" to Services.LOOPBACK)
        SpringApplicationBuilder(MvcWorkflow::class.java).web(WebApplicationType.SERVLET).properties(properties).run()
            .use { context ->
                val resources = context.getBeansOfType(AbstractOpenApiResource::class.java)
                println("FACT MVC groups resources: ${resources.keys}")
                val type = Class.forName("org.springdoc.webmvc.api.MultipleOpenApiResource")
                val multiple = context.getBeanNamesForType(type)
                println("FACT MVC groups multiple: ${multiple.toList()}")
                assertTrue(true)
            }
    }

    private companion object {
        const val DOCUMENT_SHOWN = 600
    }
}

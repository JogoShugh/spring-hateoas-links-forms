package linksforms.bdd

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.cucumber.datatable.DataTable
import io.cucumber.java.After
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import io.modelcontextprotocol.client.McpClient
import io.modelcontextprotocol.client.McpSyncClient
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport
import io.modelcontextprotocol.spec.McpSchema
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers

/** An agent on the service's MCP door, through a plain MCP client over streamable HTTP. */
class McpSteps {
    private var client: McpSyncClient? = null
    private lateinit var tools: List<String>
    private lateinit var called: McpSchema.CallToolResult

    private val base: String get() = Services.current.base

    private fun connected(): McpSyncClient = client
        ?: McpClient.sync(HttpClientStreamableHttpTransport.builder(base).build()).build().also {
            it.initialize()
            client = it
        }

    @After
    fun close() {
        client?.close()
    }

    @When("an agent lists the service's MCP tools")
    fun listTools() {
        tools = connected().listTools().tools().map { it.name() }
    }

    @Then("the tools are exactly {string}")
    fun toolsExactly(names: String) = assertEquals(names.split(", ").filter(String::isNotBlank), tools)

    @When("an agent looks")
    fun look() = call("look", emptyMap())

    @When("an agent looks at {string}")
    fun lookAt(resource: String) = call("look", mapOf("resource" to resource))

    @When("an agent acts {string} on {string} with {string}")
    fun act(act: String, resource: String, fields: String) =
        call("act", mapOf("resource" to resource, "act" to act, "fields" to mapper.readValue(fields, Map::class.java)))

    @Then("the result is resource {string} with these links:")
    fun resourceWithLinks(address: String, table: DataTable) {
        assertEquals("$base$address", result().at("/resource/address").asText(), "${result()}")
        table.asMaps().forEach { row ->
            val link = result().path("links").firstOrNull { it["rel"].asText() == row["rel"] }
            assertEquals(base + row["address"], link?.path("address")?.asText(), "${result()}")
        }
    }

    @Then("the result embeds {string} {string}")
    fun embeds(rel: String, address: String) = assertTrue(
        result().path("embedded").any { it["rel"].asText() == rel && it["address"].asText() == "$base$address" },
        "${result()}",
    )

    @Then("the result offers exactly {string}")
    fun offersExactly(acts: String) = assertEquals(
        acts.split(", ").filter(String::isNotBlank),
        result().path("acts").map { it["name"].asText() },
        "${result()}",
    )

    @Then("the result doesn't offer {string}")
    fun doesNotOffer(act: String) =
        assertFalse(result().path("acts").any { it["name"].asText() == act }, "${result()}")

    @Then("the result has no outcome")
    fun noOutcome() = assertTrue(result().path("outcome").isMissingNode, "${result()}")

    @Then("the tool refuses, saying {string}")
    fun refuses(said: String) {
        assertTrue(called.isError == true, text())
        assertTrue(said in text(), text())
    }

    @Then("the outcome is {string}")
    fun outcome(kind: String) = assertEquals(kind, result().at("/outcome/kind").asText(), "${result()}")

    @Then("the outcome is {string}, saying {string}")
    fun outcomeSaying(kind: String, said: String) {
        outcome(kind)
        assertEquals(said, result().at("/outcome/message").asText(), "${result()}")
    }

    @Then("the service still has run 1 owned by {string}")
    fun owner(owner: String) = assertEquals(owner, read("/runs/1", HAL).path("owner").asText())

    @Given("a client asking for forms over HTTP is offered a {string} form on {string} to POST {string}")
    fun offeredOverHttp(form: String, resource: String, target: String) {
        val forms = read(resource, HAL, "<$PROFILE>").path("_forms").path(form)
        assertEquals("POST", forms.path("method").asText(), "no $form form on $resource")
        assertEquals("$base$target", forms.at("/_links/target/href").asText())
    }

    private fun call(tool: String, arguments: Map<String, Any?>) {
        called = connected().callTool(McpSchema.CallToolRequest(tool, arguments))
    }

    private fun text(): String = called.content().filterIsInstance<McpSchema.TextContent>().joinToString { it.text() }

    private fun result(): JsonNode = mapper.readTree(text())

    private fun read(path: String, accept: String, profile: String? = null): JsonNode {
        val request = HttpRequest.newBuilder(URI("$base$path")).header("Accept", accept)
        profile?.let { request.header("Accept-Profile", it) }
        return mapper.readTree(http.send(request.build(), BodyHandlers.ofString()).body())
    }

    private companion object {
        const val HAL = "application/hal+json"
        const val PROFILE = "https://github.com/jbadeau/hal-schema-forms"
        val mapper = ObjectMapper()
        val http: HttpClient = HttpClient.newHttpClient()
    }
}

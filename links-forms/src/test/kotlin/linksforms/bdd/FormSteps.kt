package linksforms.bdd

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.cucumber.datatable.DataTable
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import io.github.optimumcode.json.schema.JsonSchema
import io.github.optimumcode.json.schema.ValidationError
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers

/** A plain HTTP client, as curl would be: it reads, looks at the JSON, and sends what a form says. */
class FormSteps {
    private lateinit var service: Service
    private lateinit var answer: HttpResponse<String>
    private var startFailure: Throwable? = null

    @Given("the workflow service on {word}")
    fun service(stack: String) {
        service = Services.of(stack, emptyMap())
    }

    @Given("the workflow service on {word}, configured with:")
    fun configured(stack: String, settings: DataTable) {
        service = Services.of(stack, settings.asMap())
    }

    @When("a client reads {string} without asking for forms")
    fun readPlain(path: String) = read(path, mapOf("Accept" to HAL))

    @When("a client reads {string} asking for forms")
    fun readForms(path: String) = read(path, mapOf("Accept" to HAL, "Accept-Profile" to "<$PROFILE>"))

    @When("a client reads {string} as plain text, asking for forms")
    fun readText(path: String) = read(path, mapOf("Accept" to "text/plain", "Accept-Profile" to "<$PROFILE>"))

    @When("a client reads {string} as {string}, asking for forms")
    fun readAs(path: String, accept: String) = read(path, mapOf("Accept" to accept, "Accept-Profile" to "<$PROFILE>"))

    @When("a client reads {string} asking for HAL-FORMS")
    fun readHalForms(path: String) = read(path, mapOf("Accept" to HAL_FORMS))

    @When("a client reads {string} with these headers:")
    fun readWith(path: String, headers: DataTable) = read(path, headers.asMap())

    @Given("a client has restarted step {string} of run {string} through its form")
    fun restarted(step: String, run: String) {
        readForms("/runs/$run")
        val form = form(step(step), "restart")
        val request = HttpRequest.newBuilder(URI(form.at("/_links/target/href").asText()))
            .method(form.path("method").asText(), BodyPublishers.ofString("{}"))
            .header("Content-Type", form.path("contentType").asText())
            .header("Accept", HAL)
            .build()
        val acted = client.send(request, BodyHandlers.ofString())
        assertEquals(OK, acted.statusCode(), acted.body())
    }

    @Then("the answer has no forms anywhere")
    fun noForms() = assertTrue(formsIn(body()).isEmpty(), "forms in ${answer.body()}")

    @Then("the answer names no profile")
    fun namesNoProfile() {
        assertTrue(body().at("/_links/profile").isMissingNode, answer.body())
        assertFalse(answer.headers().allValues("Link").any { "profile" in it }, "${answer.headers().map()}")
        assertFalse("profile" in answer.headers().firstValue("Content-Type").orElse(""), "${answer.headers().map()}")
    }

    @Then("the answer has these headers:")
    fun headers(table: DataTable) = table.asMaps().forEach { row ->
        val values = answer.headers().allValues(row.getValue("header")).joinToString(", ")
        assertTrue(row.getValue("value") in values, "${row["header"]}: $values")
    }

    @Then("its Link header names {string} as its profile")
    fun linkHeaderProfile(profile: String) = assertTrue(
        answer.headers().allValues("Link").any { "<$profile>" in it && "rel=\"profile\"" in it },
        "${answer.headers().allValues("Link")}",
    )

    @Then("its {string} link is {string}")
    fun link(rel: String, href: String) = assertEquals(href, body().at("/_links/$rel/href").asText(), answer.body())

    @Then("the steps offer these forms:")
    fun stepForms(table: DataTable) = table.asMaps().forEach { row ->
        val form = form(step(row.getValue("step")), row.getValue("form"))
        assertEquals(row["method"], form.path("method").asText(), "$form")
        assertEquals(service.base + row["target"], form.at("/_links/target/href").asText(), "$form")
    }

    @Then("step {string} offers no forms")
    fun stepOffersNoForms(name: String) = assertTrue(step(name).path("_forms").isEmpty, "${step(name)}")

    @Then("the run offers a {string} form to {word} {string} as {string}")
    fun runForm(name: String, method: String, target: String, contentType: String) {
        val form = runForm(name, method, target)
        assertEquals(contentType, form.path("contentType").asText(), "$form")
    }

    @Then("the run offers a {string} form to {word} {string}")
    fun runForm(name: String, method: String, target: String): JsonNode {
        val form = form(body(), name)
        assertEquals(method, form.path("method").asText(), "$form")
        assertEquals(service.base + target, form.at("/_links/target/href").asText(), "$form")
        return form
    }

    @When("the workflow service starts on {word}, configured with:")
    fun starts(stack: String, settings: DataTable) {
        startFailure = runCatching { Services.of(stack, settings.asMap()) }.exceptionOrNull()
    }

    @Then("it fails to start, naming {string}")
    fun failsNaming(name: String) {
        val failure = checkNotNull(startFailure) { "the service started" }
        val messages = generateSequence(failure) { it.cause }.mapNotNull { it.message }.toList()
        assertTrue(messages.any { name in it }, "$messages")
    }

    @Then("the answer offers a {string} form")
    fun answerOffers(name: String) {
        form(body(), name)
    }

    @Then("the answer doesn't offer a {string} form")
    fun answerDoesNotOffer(name: String) =
        assertTrue(body().path("_forms").path(name).isMissingNode, answer.body())

    @Then("the answer offers a {string} form to {word} {string}")
    fun answerForm(name: String, method: String, target: String) {
        runForm(name, method, target)
    }

    @Then("the {string} form of the run has a schema that says:")
    fun runSchema(name: String, table: DataTable) = schemaSays(form(body(), name), table)

    @Then("the {string} form of step {string} has a schema that says:")
    fun stepSchema(name: String, step: String, table: DataTable) = schemaSays(form(step(step), name), table)

    @Then("the {string} form of step {string} names the content type {string}")
    fun stepContentType(name: String, step: String, contentType: String) =
        assertEquals(contentType, form(step(step), name).path("contentType").asText())

    @Then("the {string} form of the run names no content type")
    fun runNoContentType(name: String) = assertTrue(form(body(), name).path("contentType").isMissingNode)

    @Then("the {string} form of the run is titled {string}")
    fun runFormTitled(name: String, title: String) =
        assertEquals(title, form(body(), name).path("schema").path("title").asText(), "${form(body(), name)}")

    @Then("the {string} form of the run has no title")
    fun runFormUntitled(name: String) =
        assertTrue(form(body(), name).path("schema").path("title").isMissingNode, "${form(body(), name)}")

    @Then("the {string} form of the run {word} the body {string}")
    fun runFormChecks(name: String, verdict: String, fields: String) {
        val schema = form(body(), name).path("schema").toString()
        val errors = mutableListOf<ValidationError>()
        val valid = JsonSchema.fromDefinition(schema).validate(Json.parseToJsonElement(fields), errors::add)
        when (verdict) {
            "accepts" -> assertTrue(valid, "$fields against $schema: $errors")
            "refuses" -> assertFalse(valid, "$fields against $schema")
            else -> error("a form accepts or refuses a body, not $verdict")
        }
    }

    @Then("no form in the answer points outside its own schema")
    fun formsStandAlone() = formsIn(body()).flatMap { it.elements().asSequence().toList() }.forEach { form ->
        refsIn(form.path("schema")).forEach { assertTrue(it.startsWith("#/\$defs/"), "$it in $form") }
    }

    @Then("the answer is {int} as {string}")
    fun answerIs(status: Int, type: String) {
        assertEquals(status, answer.statusCode(), answer.body())
        assertTrue(answer.headers().firstValue("Content-Type").orElse("").startsWith(type), "${answer.headers().map()}")
    }

    @Then("the answer has no templates at all")
    fun noTemplatesAtAll() = assertTrue(body().path("_templates").isMissingNode, answer.body())

    @Then("the answer offers these templates:")
    fun templatesOffered(table: DataTable) = table.asMaps().forEach { row ->
        val template = template(row.getValue("template"))
        assertEquals(row["method"], template.path("method").asText(), "$template")
        assertEquals("${service.base}${row["target"]}", template.path("target").asText(), "$template")
    }

    @Then("the answer offers no templates")
    fun noTemplates() = assertTrue(templates().isEmpty, answer.body())

    @Then("the answer offers no {string} template")
    fun noTemplate(name: String) = assertTrue(templates().path(name).isMissingNode, answer.body())

    @Then("the answer's templates are exactly {string}")
    fun templatesExactly(names: String) =
        assertEquals(names.split(", "), templates().fieldNames().asSequence().toList(), answer.body())

    @Then("the run has a {string} link")
    fun runHasLink(rel: String) = assertFalse(body().at("/_links/$rel").isMissingNode, answer.body())

    @Then("the {string} template has these properties:")
    fun templateProperties(name: String, table: DataTable) = table.asMaps().forEach { row ->
        val property = template(name).path("properties").firstOrNull { it.path("name").asText() == row["name"] }
        assertEquals(row["value"], property?.path(row.getValue("attribute"))?.asText(), "${template(name)}")
    }

    @Then("these links of the run have no form:")
    fun runLinksWithoutForms(table: DataTable) = linksWithoutForms(body(), table)

    @Then("these links of step {string} have no form:")
    fun stepLinksWithoutForms(name: String, table: DataTable) = linksWithoutForms(step(name), table)

    /** Each link is there, as the service gave it, and has no form beside it. */
    private fun linksWithoutForms(resource: JsonNode, table: DataTable) =
        table.asMaps().map { it.getValue("link") }.forEach { rel ->
            assertFalse(resource.at("/_links/$rel").isMissingNode, "no $rel link in $resource")
            assertTrue(resource.path("_forms").path(rel).isMissingNode, "a $rel form in $resource")
        }

    @Then("the answer is plain text:")
    fun plainText(text: String) {
        assertTrue(answer.headers().firstValue("Content-Type").orElse("").startsWith("text/plain"))
        assertEquals("$text\n", answer.body())
    }

    private fun read(path: String, headers: Map<String, String>) {
        val request = HttpRequest.newBuilder(URI("${service.base}$path")).GET()
        // A header a table leaves blank is not sent.
        headers.filterValues { !it.isNullOrBlank() }.forEach(request::header)
        answer = client.send(request.build(), BodyHandlers.ofString())
    }

    private fun body(): JsonNode = mapper.readTree(answer.body())

    private fun step(name: String): JsonNode =
        body().at("/_embedded/steps").firstOrNull { it.path("name").asText() == name } ?: error("no step $name")

    private fun form(resource: JsonNode, name: String): JsonNode =
        resource.path("_forms").path(name).also { assertFalse(it.isMissingNode, "no $name form in $resource") }

    private fun schemaSays(form: JsonNode, table: DataTable) = table.asMaps().forEach { row ->
        assertEquals(row["value"], form.path("schema").at(row.getValue("pointer")).asText(), "$form")
    }

    private fun templates(): JsonNode =
        body().path("_templates").also { assertTrue(it.isObject, "no _templates in ${answer.body()}") }

    private fun template(name: String): JsonNode =
        templates().path(name).also { assertFalse(it.isMissingNode, "no $name template in ${answer.body()}") }

    private fun refsIn(node: JsonNode): List<String> =
        listOfNotNull(node.get("\$ref")?.asText()) + node.elements().asSequence().flatMap { refsIn(it) }.toList()

    private fun formsIn(node: JsonNode): List<JsonNode> =
        listOfNotNull(node.get("_forms")) + node.elements().asSequence().flatMap { formsIn(it) }.toList()

    private companion object {
        const val HAL = "application/hal+json"
        const val HAL_FORMS = "application/prs.hal-forms+json"
        const val PROFILE = "https://github.com/jbadeau/hal-schema-forms"
        const val OK = 200
        val client: HttpClient = HttpClient.newHttpClient()
        val mapper = ObjectMapper()
    }
}

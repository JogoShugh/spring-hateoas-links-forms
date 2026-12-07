package linksforms.workflow

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.hateoas.EntityModel
import org.springframework.hateoas.Link
import org.springframework.hateoas.LinkRelation
import org.springframework.hateoas.RepresentationModel
import org.springframework.hateoas.mediatype.hal.HalModelBuilder

/**
 * A workflow engine as a stock Spring service writes one: runs of steps, and links that depend on
 * state. A failed step can be restarted, skipped by someone who knows what that does, a running
 * one cancelled, an unfinished run handed to someone else, discarded, or locked and prioritized
 * by an admin. Nothing here names a form.
 */
enum class Status { SUCCEEDED, FAILED, RUNNING }

class Step(val name: String, var status: Status)

class Run(val id: String, var owner: String, val steps: List<Step>, val log: String) {
    val finished: Boolean get() = steps.all { it.status == Status.SUCCEEDED }
    var locked: Boolean = false
    var prioritized: Boolean = false
    val escalations = mutableListOf<Escalate>()
    val comments = mutableListOf<Comment>()
}

/** What a client sends to hand a run to someone else. */
class Reassign(
    @field:NotBlank val owner: String? = null,
    @field:Size(max = 200) val note: String? = null,
)

const val ESCALATE_SUMMARY = "Escalate a run"
const val ESCALATE_DESCRIPTION = "Ask another team for help. Only an unfinished run can be escalated."
const val COMMENT_SUMMARY = "Comment on a run"
const val DISCARD_SUMMARY = "Discard a run"
const val DISCARD_DESCRIPTION = "Throw the run away, with its steps and its log."
const val HAL_JSON = "application/hal+json"

/** Someone on another team, asked for help. */
class Contact(
    @field:Schema(description = "Who to ask", example = "Priya Nair") val name: String? = null,
    @field:Schema(description = "Their team", example = "build-infra") val team: String? = null,
)

/** What a client sends to ask another team for help with a run. */
class Escalate(
    @field:NotBlank
    @field:Schema(description = "Why the run needs help", example = "unit-tests keeps failing")
    val reason: String? = null,
    @field:Size(max = 200) @field:Schema(nullable = true, types = ["string", "null"]) val note: String? = null,
    val to: Contact? = null,
    val cc: Contact? = null,
)

/** A comment on a run, with replies that are comments too. */
class Comment(
    @field:NotBlank val text: String? = null,
    val replies: List<Comment> = emptyList(),
)

class RunState(val id: String, val owner: String, val finished: Boolean)

class StepState(val name: String, val status: Status)

class WorkflowStore {
    private val runs = mutableMapOf<String, Run>()

    init {
        reset()
    }

    fun reset() {
        runs.clear()
        runs["1"] = Run(
            "1",
            "Dana Reyes",
            listOf(Step("checkout", Status.SUCCEEDED), Step("unit-tests", Status.FAILED), Step("lint", Status.RUNNING)),
            "checkout: ok\nunit-tests: 3 failed\n",
        )
        runs["2"] = Run("2", "Sam Ortiz", listOf(Step("checkout", Status.SUCCEEDED)), "checkout: ok\n")
    }

    fun run(id: String): Run = runs[id] ?: throw NoSuchElementException("no run $id")

    fun step(id: String, name: String): Step = run(id).steps.first { it.name == name }

    fun discard(id: String) {
        runs.remove(id)
    }
}

/** A run's card, written by hand with its own template, as a service that does HAL-FORMS itself writes. */
object RunCard {
    fun of(run: Run, base: String): Map<String, Any> {
        val self = "$base/runs/${run.id}"
        return mapOf(
            "owner" to run.owner,
            "_links" to mapOf(
                "self" to mapOf("href" to "$self/card"),
                "reassign" to mapOf("href" to "$self/assignment"),
            ),
            "_templates" to mapOf(
                "default" to mapOf(
                    "method" to "POST",
                    "target" to "$self/assignment",
                    "properties" to emptyList<Any>(),
                ),
            ),
        )
    }
}

/** The HAL of a run and its steps, with the links each one's state allows. */
object WorkflowModels {
    fun run(run: Run, base: String): RepresentationModel<*> {
        val self = "$base/runs/${run.id}"
        val links = buildList {
            add(Link.of(self))
            add(Link.of("$self/log", "log"))
            add(Link.of("https://docs.example.com/workflows", "docs"))
            if (!run.finished) {
                add(Link.of("$self/assignment", "reassign"))
                add(Link.of(self, "discard"))
                add(Link.of("$self/escalation", "escalate"))
                add(Link.of("$self/comments", "comment"))
                add(Link.of("$base/admin/runs/${run.id}/lock", "lock"))
                add(Link.of("$base/admin/runs/${run.id}/priority", "prioritize"))
            }
        }
        return HalModelBuilder.halModelOf(RunState(run.id, run.owner, run.finished))
            .links(links)
            .embed(run.steps.map { step(run, it, base) }, LinkRelation.of("steps"))
            .build()
    }

    fun step(run: Run, step: Step, base: String): EntityModel<StepState> {
        val self = "$base/runs/${run.id}/steps/${step.name}"
        val links = buildList {
            add(Link.of(self))
            when (step.status) {
                Status.FAILED -> {
                    add(Link.of("$self/restart", "restart"))
                    add(Link.of("$self/skip", "skip"))
                }
                Status.RUNNING -> add(Link.of("$self/cancel", "cancel"))
                Status.SUCCEEDED -> Unit
            }
        }
        return EntityModel.of(StepState(step.name, step.status), links)
    }
}

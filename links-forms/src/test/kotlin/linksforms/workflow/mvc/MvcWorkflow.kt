package linksforms.workflow.mvc

import io.swagger.v3.oas.annotations.Hidden
import io.swagger.v3.oas.annotations.Operation
import jakarta.validation.Valid
import linksforms.FormsFor
import linksforms.NoForm
import linksforms.NoMcp
import linksforms.workflow.COMMENT_SUMMARY
import linksforms.workflow.Comment
import linksforms.workflow.DISCARD_DESCRIPTION
import linksforms.workflow.DISCARD_SUMMARY
import linksforms.workflow.ESCALATE_DESCRIPTION
import linksforms.workflow.ESCALATE_SUMMARY
import linksforms.workflow.Escalate
import linksforms.workflow.HAL_JSON
import linksforms.workflow.Reassign
import linksforms.workflow.RunCard
import linksforms.workflow.Status
import linksforms.workflow.WorkflowModels
import linksforms.workflow.WorkflowStore
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.context.annotation.Bean
import org.springframework.hateoas.EntityModel
import org.springframework.hateoas.RepresentationModel
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.support.ServletUriComponentsBuilder

/** The workflow service on Spring MVC, as a stock Spring Boot application with Spring HATEOAS. */
@SpringBootApplication
class MvcWorkflow {
    @Bean
    fun workflowStore() = WorkflowStore()
}

@RestController
class MvcRuns(private val store: WorkflowStore) {
    private fun base() = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString()

    @GetMapping("/runs/{id}")
    fun run(@PathVariable id: String): RepresentationModel<*> = WorkflowModels.run(store.run(id), base())

    @GetMapping("/runs/{id}/card", produces = [HAL_JSON])
    fun card(@PathVariable id: String): Map<String, Any> = RunCard.of(store.run(id), base())

    @GetMapping("/runs/{id}/log", produces = [MediaType.TEXT_PLAIN_VALUE])
    fun log(@PathVariable id: String): String = store.run(id).log

    @FormsFor(MediaType.APPLICATION_JSON_VALUE)
    @GetMapping("/runs/{id}/steps/{name}")
    fun step(@PathVariable id: String, @PathVariable name: String): EntityModel<*> =
        WorkflowModels.step(store.run(id), store.step(id, name), base())

    @PostMapping("/runs/{id}/steps/{name}/restart")
    fun restart(@PathVariable id: String, @PathVariable name: String): EntityModel<*> {
        store.step(id, name).status = Status.RUNNING
        return step(id, name)
    }

    @PostMapping("/runs/{id}/steps/{name}/cancel")
    fun cancel(@PathVariable id: String, @PathVariable name: String): EntityModel<*> {
        store.step(id, name).status = Status.FAILED
        return step(id, name)
    }

    @NoForm
    @PostMapping("/runs/{id}/steps/{name}/skip")
    fun skip(@PathVariable id: String, @PathVariable name: String): EntityModel<*> {
        store.step(id, name).status = Status.SUCCEEDED
        return step(id, name)
    }

    @Hidden
    @PostMapping("/runs/{id}/assignment")
    fun reassign(@PathVariable id: String, @Valid @RequestBody body: Reassign): RepresentationModel<*> {
        store.run(id).owner = body.owner.orEmpty()
        return run(id)
    }

    @Operation(summary = ESCALATE_SUMMARY, description = ESCALATE_DESCRIPTION)
    @PostMapping("/runs/{id}/escalation")
    fun escalate(@PathVariable id: String, @Valid @RequestBody body: Escalate): RepresentationModel<*> {
        store.run(id).escalations += body
        return run(id)
    }

    @NoMcp
    @Operation(summary = COMMENT_SUMMARY)
    @PostMapping("/runs/{id}/comments")
    fun comment(@PathVariable id: String, @Valid @RequestBody body: Comment): RepresentationModel<*> {
        store.run(id).comments += body
        return run(id)
    }

    @Operation(summary = DISCARD_SUMMARY, description = DISCARD_DESCRIPTION)
    @DeleteMapping("/runs/{id}")
    fun discard(@PathVariable id: String): ResponseEntity<Void> {
        store.discard(id)
        return ResponseEntity.noContent().build()
    }
}

/** What admins do to a run. */
@NoForm
@RestController
class MvcRunAdmin(private val store: WorkflowStore) {
    private fun base() = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString()

    @PostMapping("/admin/runs/{id}/lock")
    fun lock(@PathVariable id: String): RepresentationModel<*> {
        store.run(id).locked = true
        return WorkflowModels.run(store.run(id), base())
    }

    @PostMapping("/admin/runs/{id}/priority")
    fun prioritize(@PathVariable id: String): RepresentationModel<*> {
        store.run(id).prioritized = true
        return WorkflowModels.run(store.run(id), base())
    }
}

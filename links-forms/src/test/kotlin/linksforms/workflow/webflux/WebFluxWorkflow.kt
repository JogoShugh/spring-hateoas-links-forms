package linksforms.workflow.webflux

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
import org.springframework.context.annotation.Import
import org.springframework.hateoas.EntityModel
import org.springframework.hateoas.RepresentationModel
import org.springframework.hateoas.config.EnableHypermediaSupport
import org.springframework.hateoas.config.EnableHypermediaSupport.HypermediaType
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.server.reactive.ServerHttpRequest
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.util.UriComponentsBuilder
import reactor.core.publisher.Mono

/**
 * The workflow service on Spring WebFlux, on Netty. A WebFlux application turns HAL on itself,
 * as Spring HATEOAS documents; Spring Boot does that only for MVC.
 */
@SpringBootApplication
@EnableHypermediaSupport(type = [HypermediaType.HAL])
@Import(NettyServer::class)
class WebFluxWorkflow {
    @Bean
    fun workflowStore() = WorkflowStore()
}

@RestController
class WebFluxRuns(private val store: WorkflowStore) {
    private fun base(request: ServerHttpRequest) =
        UriComponentsBuilder.fromUri(request.uri).replacePath(request.path.contextPath().value())
            .replaceQuery(null).toUriString()

    @GetMapping("/runs/{id}")
    fun run(@PathVariable id: String, request: ServerHttpRequest): Mono<RepresentationModel<*>> =
        Mono.fromCallable { WorkflowModels.run(store.run(id), base(request)) }

    @GetMapping("/runs/{id}/card", produces = [HAL_JSON])
    fun card(@PathVariable id: String, request: ServerHttpRequest): Mono<Map<String, Any>> =
        Mono.fromCallable { RunCard.of(store.run(id), base(request)) }

    @GetMapping("/runs/{id}/log", produces = [MediaType.TEXT_PLAIN_VALUE])
    fun log(@PathVariable id: String): Mono<String> = Mono.fromCallable { store.run(id).log }

    @FormsFor(MediaType.APPLICATION_JSON_VALUE)
    @GetMapping("/runs/{id}/steps/{name}")
    fun step(@PathVariable id: String, @PathVariable name: String, request: ServerHttpRequest): Mono<EntityModel<*>> =
        Mono.fromCallable { WorkflowModels.step(store.run(id), store.step(id, name), base(request)) }

    @PostMapping("/runs/{id}/steps/{name}/restart")
    fun restart(
        @PathVariable id: String,
        @PathVariable name: String,
        request: ServerHttpRequest,
    ): Mono<EntityModel<*>> {
        store.step(id, name).status = Status.RUNNING
        return step(id, name, request)
    }

    @PostMapping("/runs/{id}/steps/{name}/cancel")
    fun cancel(
        @PathVariable id: String,
        @PathVariable name: String,
        request: ServerHttpRequest,
    ): Mono<EntityModel<*>> {
        store.step(id, name).status = Status.FAILED
        return step(id, name, request)
    }

    @NoForm
    @PostMapping("/runs/{id}/steps/{name}/skip")
    fun skip(
        @PathVariable id: String,
        @PathVariable name: String,
        request: ServerHttpRequest,
    ): Mono<EntityModel<*>> {
        store.step(id, name).status = Status.SUCCEEDED
        return step(id, name, request)
    }

    @Hidden
    @PostMapping("/runs/{id}/assignment")
    fun reassign(
        @PathVariable id: String,
        @Valid @RequestBody body: Mono<Reassign>,
        request: ServerHttpRequest,
    ): Mono<RepresentationModel<*>> = body.map {
        store.run(id).owner = it.owner.orEmpty()
        WorkflowModels.run(store.run(id), base(request))
    }

    @Operation(summary = ESCALATE_SUMMARY, description = ESCALATE_DESCRIPTION)
    @PostMapping("/runs/{id}/escalation")
    fun escalate(
        @PathVariable id: String,
        @Valid @RequestBody body: Mono<Escalate>,
        request: ServerHttpRequest,
    ): Mono<RepresentationModel<*>> = body.map {
        store.run(id).escalations += it
        WorkflowModels.run(store.run(id), base(request))
    }

    @NoMcp
    @Operation(summary = COMMENT_SUMMARY)
    @PostMapping("/runs/{id}/comments")
    fun comment(
        @PathVariable id: String,
        @Valid @RequestBody body: Mono<Comment>,
        request: ServerHttpRequest,
    ): Mono<RepresentationModel<*>> = body.map {
        store.run(id).comments += it
        WorkflowModels.run(store.run(id), base(request))
    }

    @Operation(summary = DISCARD_SUMMARY, description = DISCARD_DESCRIPTION)
    @DeleteMapping("/runs/{id}")
    fun discard(@PathVariable id: String): Mono<ResponseEntity<Void>> = Mono.fromCallable {
        store.discard(id)
        ResponseEntity.noContent().build()
    }
}

/** What admins do to a run. */
@NoForm
@RestController
class WebFluxRunAdmin(private val store: WorkflowStore) {
    private fun base(request: ServerHttpRequest) =
        UriComponentsBuilder.fromUri(request.uri).replacePath(request.path.contextPath().value())
            .replaceQuery(null).toUriString()

    @PostMapping("/admin/runs/{id}/lock")
    fun lock(@PathVariable id: String, request: ServerHttpRequest): Mono<RepresentationModel<*>> =
        Mono.fromCallable {
            store.run(id).locked = true
            WorkflowModels.run(store.run(id), base(request))
        }

    @PostMapping("/admin/runs/{id}/priority")
    fun prioritize(@PathVariable id: String, request: ServerHttpRequest): Mono<RepresentationModel<*>> =
        Mono.fromCallable {
            store.run(id).prioritized = true
            WorkflowModels.run(store.run(id), base(request))
        }
}

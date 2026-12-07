package linksforms.autoconfigure

import com.fasterxml.jackson.databind.node.ObjectNode
import linksforms.Asking
import linksforms.HAL_SCHEMA_FORMS
import linksforms.JsonSchemas
import linksforms.LinksForms
import linksforms.LoneTemplate
import linksforms.OpenApiSchemas
import linksforms.Operation
import linksforms.reactive.LinksFormsWebFilter
import linksforms.servlet.LinksFormsServletFilter
import linksforms.spring.ExcludedOperation
import linksforms.spring.HandlerOperations
import linksforms.spring.Mapping
import linksforms.spring.MediaTypeNames
import linksforms.spring.MediaTypePaths
import linksforms.spring.MediaTypeRules
import org.springdoc.api.AbstractOpenApiResource
import org.springdoc.api.LinksFormsSpringdoc
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** What a service may set, under `linksforms`. None of it is needed. */
@ConfigurationProperties("linksforms")
class LinksFormsProperties {
    /** The profile forms follow: a client names it to ask for them, and an answer names it when it has them. */
    var profile: String = HAL_SCHEMA_FORMS

    /**
     * Where forms' schemas come from: `springdoc`, the service's own OpenAPI document when springdoc is there,
     * or `generated`, from the type each act reads. An act springdoc doesn't list gets the generated one.
     */
    var schemas: String = SPRINGDOC

    /** HAL-FORMS templates, for a client that asks for them by media type. */
    var halForms: HalForms = HalForms()

    class HalForms {
        /** Whether a client asking for `application/prs.hal-forms+json` gets templates. On: a client must ask. */
        var enabled: Boolean = true

        /**
         * How a lone template is keyed: `rel`, by its act's rel, or `default`, as the HAL-FORMS spec suggests.
         * Several templates are always keyed by rel.
         */
        var loneTemplate: LoneTemplate = LoneTemplate.REL
    }

    /** By rel, the method a link means when its target answers more than one act, such as `discard: DELETE`. */
    var methods: Map<String, String> = emptyMap()

    /** Acts kept out of forms, beside those marked `@NoForm`. Their links stay: those are the service's to give. */
    var exclude: Exclude = Exclude()

    class Exclude {
        /** Rels whose links get no form, such as `discard`. */
        var rels: List<String> = emptyList()

        /** Operations that get no form, each a method and a path pattern, such as `POST /runs/{id}/assignment`. */
        var operations: List<String> = emptyList()
    }

    /**
     * By media type, the answers that get forms, beside handlers marked `@FormsFor`. A key is Spring's name for
     * a type in kebab case (`json` or `application-json`, `problem-json`, `hal-json`), or a type written whole
     * in brackets (`[application/vnd.acme+json]`). By default only `hal-json` gets forms, on every path.
     */
    var mediaTypes: Map<String, TypePaths> = emptyMap()

    class TypePaths {
        /** Path patterns whose answers get forms, such as `/runs/{id}`. Every path must be written out. */
        var paths: List<String>? = null

        /** Path patterns whose answers never get forms, whatever opts them in. */
        var excludePaths: List<String> = emptyList()
    }

    companion object {
        const val SPRINGDOC = "springdoc"
        const val GENERATED = "generated"
    }
}

/**
 * links-forms in a Spring Boot service: on its classpath, it is on. Each web stack gets its own filter,
 * loaded only when that stack is the one running.
 */
@AutoConfiguration
@EnableConfigurationProperties(LinksFormsProperties::class)
class LinksFormsAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    fun linksFormsSchemas() = JsonSchemas()

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = ["org.springframework.web.servlet.DispatcherServlet"])
    class Servlet {
        @Bean
        fun linksFormsServletFilter(
            properties: LinksFormsProperties,
            schemas: JsonSchemas,
            described: ObjectProvider<OpenApiSchemas>,
            mappings: ObjectProvider<org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping>,
        ) = LinksFormsServletFilter(
            forms(properties, sources(schemas, described)) {
                mappings.orderedStream().toList().flatMap(LinksFormsServletFilter::mappings)
            },
            Asking(properties.profile, properties.halForms.enabled),
            properties.halForms.loneTemplate,
        )
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
    @ConditionalOnClass(name = ["org.springframework.web.reactive.DispatcherHandler"])
    class Reactive {
        @Bean
        fun linksFormsWebFilter(
            properties: LinksFormsProperties,
            schemas: JsonSchemas,
            described: ObjectProvider<OpenApiSchemas>,
            mappings: ObjectProvider<org.springframework.web.reactive.result.method.RequestMappingInfoHandlerMapping>,
        ) = LinksFormsWebFilter(
            forms(properties, sources(schemas, described)) {
                mappings.orderedStream().toList().flatMap(LinksFormsWebFilter::mappings)
            },
            Asking(properties.profile, properties.halForms.enabled),
            properties.halForms.loneTemplate,
        )
    }

    /** springdoc's document as forms' schemas, when springdoc is there and the service hasn't turned it off. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = ["org.springdoc.api.AbstractOpenApiResource"])
    @ConditionalOnProperty(
        prefix = "linksforms",
        name = ["schemas"],
        havingValue = LinksFormsProperties.SPRINGDOC,
        matchIfMissing = true,
    )
    class Springdoc {
        @Bean
        fun linksFormsOpenApiSchemas(resources: ObjectProvider<AbstractOpenApiResource>) =
            OpenApiSchemas { LinksFormsSpringdoc(resources.orderedStream().findFirst().orElseThrow())() }
    }

    private companion object {
        /**
         * A form's schema: the OpenAPI document's for its act, when there is one, else generated from the type of
         * the body it reads. An act with neither has none.
         */
        fun sources(schemas: JsonSchemas, described: ObjectProvider<OpenApiSchemas>): (Operation) -> ObjectNode? {
            val document = described.ifAvailable
            return { operation -> document?.invoke(operation) ?: operation.body?.let { schemas(it) } }
        }

        fun forms(
            properties: LinksFormsProperties,
            schemas: (Operation) -> ObjectNode?,
            mappings: () -> List<Mapping>,
        ): LinksForms {
            require(properties.schemas in setOf(LinksFormsProperties.SPRINGDOC, LinksFormsProperties.GENERATED)) {
                "linksforms.schemas: \"${properties.schemas}\" is neither springdoc nor generated."
            }
            val operations = HandlerOperations(mappings, properties.exclude.operations.map(::ExcludedOperation))
            val mediaTypes = MediaTypeRules(mediaTypePaths(properties.mediaTypes), operations::formsFor)
            return LinksForms(
                operations,
                schemas,
                properties.methods,
                properties.profile,
                properties.exclude.rels.map(String::trim).toSet(),
                mediaTypes::takes,
            )
        }

        /** The settings by media type; HAL keeps every path unless its paths are set. Fails on an unknown name. */
        fun mediaTypePaths(settings: Map<String, LinksFormsProperties.TypePaths>): Map<String, MediaTypePaths> =
            settings.entries.groupBy({ MediaTypeNames.resolve(it.key) }, { it.value }).mapValues { (type, all) ->
                val default = if (type == MediaTypeNames.HAL) listOf(MediaTypeRules.EVERY_PATH) else emptyList()
                val paths = all.mapNotNull { it.paths }.ifEmpty { listOf(default) }.flatten()
                MediaTypePaths(paths, all.flatMap { it.excludePaths })
            }
    }
}

package linksforms.spring

import linksforms.FormsFor
import linksforms.NoForm
import linksforms.Operation
import linksforms.Operations
import org.springframework.core.ReactiveAdapterRegistry
import org.springframework.core.ResolvableType
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.http.HttpEntity
import org.springframework.http.MediaType
import org.springframework.http.server.PathContainer
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMethod
import org.springframework.web.method.HandlerMethod
import org.springframework.web.util.pattern.PathPattern
import org.springframework.web.util.pattern.PathPatternParser
import java.lang.reflect.Type

/** One request mapping, MVC or WebFlux: the paths it matches, the methods it answers, its handler, what it reads. */
class Mapping(
    val patterns: List<PathPattern>,
    val methods: Set<String>,
    val handler: HandlerMethod,
    val consumes: Set<MediaType>,
) {
    companion object {
        /** A mapping that names no method answers every one. */
        fun methods(declared: Set<RequestMethod>): Set<String> =
            declared.ifEmpty { RequestMethod.entries.toSet() }.map { it.name }.toSet()

        /** A pattern as Spring writes it, or null for an old-style one the path-pattern parser refuses. */
        fun pattern(text: String): PathPattern? =
            runCatching { PathPatternParser.defaultInstance.parse(text) }.getOrNull()
    }
}

/**
 * An operation a setting keeps out of forms: a method and a path pattern, written the way a controller
 * maps it, such as `POST /runs/{id}/assignment`. Spring's pattern wildcards work too.
 */
class ExcludedOperation(text: String) {
    private val method: String
    private val pattern: PathPattern

    init {
        val parts = text.trim().split(Regex("\\s+"), limit = 2)
        require(parts.size == 2) { "\"$text\" is no operation: write a method and a path, as POST /admin/**" }
        method = parts[0].uppercase()
        pattern = PathPatternParser.defaultInstance.parse(parts[1])
    }

    fun matches(method: String, path: PathContainer): Boolean = method == this.method && pattern.matches(path)
}

/**
 * The acts a Spring service answers at a path, read from its request mappings. For each method the most
 * specific pattern that matches wins, as it does when Spring dispatches. Mappings are read once, at the
 * first request, when every handler is registered.
 *
 * An act is kept out of forms when its handler method or controller is marked [NoForm], or a setting
 * names it in [excluded].
 */
class HandlerOperations(
    mappings: () -> List<Mapping>,
    private val excluded: List<ExcludedOperation> = emptyList(),
) : Operations {
    private val all by lazy(mappings)

    override fun at(path: String): List<Operation> {
        val container = PathContainer.parsePath(path)
        return handlers(container).map { (method, matched) ->
            operation(method, matched, excluded.any { it.matches(method, container) })
        }
    }

    /**
     * The media types the handler that answers [method] at [path] names in [FormsFor], with its controller's,
     * each as type and subtype in lower case.
     */
    fun formsFor(method: String, path: String): Set<String> {
        val handler = handlers(PathContainer.parsePath(path))[method.uppercase()]?.second?.handler
            ?: return emptySet()
        return listOfNotNull(
            handler.getMethodAnnotation(FormsFor::class.java),
            AnnotatedElementUtils.findMergedAnnotation(handler.beanType, FormsFor::class.java),
        ).flatMap { it.value.toList() }.map(MediaTypeNames::essence).toSet()
    }

    /** Whether the handler that answers [method] at [path], or its controller, is marked with [annotation]. */
    fun marked(method: String, path: String, annotation: Class<out Annotation>): Boolean =
        handlers(PathContainer.parsePath(path))[method.uppercase()]?.second?.handler
            ?.let { marked(it, annotation) } ?: false

    /**
     * By method, the pattern and mapping that answer it at [path]: the most specific pattern wins, as when
     * Spring dispatches.
     */
    private fun handlers(path: PathContainer): Map<String, Pair<PathPattern, Mapping>> =
        all.flatMap { mapping -> mapping.patterns.filter { it.matches(path) }.map { it to mapping } }
            .flatMap { (pattern, mapping) -> mapping.methods.map { Triple(it, pattern, mapping) } }
            .groupBy { it.first }
            .mapValues { (_, matches) ->
                matches.minWith(compareBy(PathPattern.SPECIFICITY_COMPARATOR) { it.second })
                    .let { it.second to it.third }
            }

    private fun operation(method: String, matched: Pair<PathPattern, Mapping>, excludedBySetting: Boolean): Operation {
        val (pattern, mapping) = matched
        return Operation(
            method,
            bodyOf(mapping.handler),
            mapping.consumes.firstOrNull()?.toString(),
            noForm = excludedBySetting || marked(mapping.handler, NoForm::class.java),
            pattern = pattern.patternString,
        )
    }

    private fun marked(handler: HandlerMethod, annotation: Class<out Annotation>): Boolean =
        handler.hasMethodAnnotation(annotation) || AnnotatedElementUtils.hasAnnotation(handler.beanType, annotation)

    /** The type of the handler's `@RequestBody`, out of any `Mono`, `Flux` or `HttpEntity` around it. */
    private fun bodyOf(handler: HandlerMethod): Type? = handler.methodParameters
        .firstOrNull { it.hasParameterAnnotation(RequestBody::class.java) }
        ?.let { unwrapped(ResolvableType.forMethodParameter(it)) }

    private fun unwrapped(type: ResolvableType): Type {
        val raw = type.resolve()
        val wrapped = raw != null &&
            (REACTIVE.getAdapter(raw) != null || HttpEntity::class.java.isAssignableFrom(raw))
        return if (wrapped) type.getGeneric(0).type else type.type
    }

    private companion object {
        val REACTIVE: ReactiveAdapterRegistry = ReactiveAdapterRegistry.getSharedInstance()
    }
}

package linksforms.spring

import org.springframework.http.MediaType
import org.springframework.http.server.PathContainer
import org.springframework.web.util.pattern.PathPattern
import org.springframework.web.util.pattern.PathPatternParser
import java.lang.reflect.Modifier

/**
 * Media types by the names a setting uses. A name is Spring's own, as `MediaType` declares it, in kebab case:
 * `application-json` for `APPLICATION_JSON`, or `json` for short, leaving out `application-`. `hal-json` is
 * `application/hal+json`, whether Spring HATEOAS is there or not. A name with a slash is a media type itself.
 */
object MediaTypeNames {
    private const val HAL_JSON = "application/hal+json"

    private val spring: Map<String, MediaType> = MediaType::class.java.fields
        .filter { Modifier.isStatic(it.modifiers) && it.type == MediaType::class.java }
        .associate { it.name to it.get(null) as MediaType }

    /** The media type [name] means, as type and subtype in lower case. Fails on a name that means none. */
    fun resolve(name: String): String {
        val trimmed = name.trim()
        if ('/' in trimmed) return essence(trimmed)
        val constant = trimmed.uppercase().replace('-', '_')
        val type = when (constant) {
            "HAL_JSON", "APPLICATION_HAL_JSON" -> HAL_JSON
            else -> (spring[constant] ?: spring["APPLICATION_$constant"])?.let { essence(it.toString()) }
        }
        return requireNotNull(type) {
            "linksforms.media-types: \"$name\" names no media type. Use Spring's name for one, such as json, " +
                "problem-json or hal-json, or write it whole in brackets, such as [application/vnd.acme+json]."
        }
    }

    /** A media type's type and subtype in lower case, without parameters. */
    fun essence(mediaType: String): String = MediaType.parseMediaType(mediaType).let { "${it.type}/${it.subtype}" }
        .lowercase()

    const val HAL = HAL_JSON
}

/** For one media type, the path patterns whose answers get forms, and those that never do. */
class MediaTypePaths(paths: List<String>, excludePaths: List<String>) {
    private val included = patterns(paths)
    private val excluded = patterns(excludePaths)

    fun includes(path: PathContainer): Boolean = included.any { it.matches(path) }

    fun excludes(path: PathContainer): Boolean = excluded.any { it.matches(path) }

    private companion object {
        fun patterns(texts: List<String>): List<PathPattern> =
            texts.map(String::trim).filter(String::isNotEmpty).map(PathPatternParser.defaultInstance::parse)
    }
}

/**
 * Which answers a service opted in to forms, by media type. An answer gets forms when its type's [paths]
 * include its path, or its handler names the type in `@FormsFor` ([marked]); and never when its type's paths
 * exclude its path. `application/hal+json` gets every path unless the service says otherwise.
 */
class MediaTypeRules(
    paths: Map<String, MediaTypePaths>,
    private val marked: (method: String, path: String) -> Set<String> = { _, _ -> emptySet() },
) {
    private val paths = mapOf(MediaTypeNames.HAL to MediaTypePaths(listOf(EVERY_PATH), emptyList())) + paths

    fun takes(mediaType: String, method: String, path: String): Boolean {
        val container = PathContainer.parsePath(path)
        val rules = paths[mediaType]
        if (rules != null && rules.excludes(container)) return false
        return rules?.includes(container) == true || mediaType in marked(method, path)
    }

    companion object {
        const val EVERY_PATH = "/**"
    }
}

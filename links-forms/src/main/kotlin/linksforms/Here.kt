package linksforms

import java.net.URI

/** Where a request arrived. A link is this service's own when it points at the same host, port and context path. */
class Here(private val origin: URI, private val contextPath: String) {
    /** The path of [href] within this service, or null when it points at another one. */
    fun pathOf(href: String): String? {
        val uri = runCatching { origin.resolve(href) }.getOrNull()
        val path = uri?.rawPath.orEmpty()
        val ours = uri != null && uri.host == origin.host && port(uri) == port(origin) && path.startsWith(contextPath)
        return path.removePrefix(contextPath).takeIf { ours }
    }

    private fun port(uri: URI): Int = when {
        uri.port != -1 -> uri.port
        uri.scheme == "https" -> HTTPS
        else -> HTTP
    }

    private companion object {
        const val HTTP = 80
        const val HTTPS = 443
    }
}

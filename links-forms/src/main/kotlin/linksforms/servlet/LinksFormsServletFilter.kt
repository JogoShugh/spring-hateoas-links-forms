package linksforms.servlet

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletResponse
import linksforms.Asking
import linksforms.HAL_FORMS
import linksforms.Here
import linksforms.LinksForms
import linksforms.LoneTemplate
import linksforms.spring.Mapping
import org.springframework.http.HttpHeaders
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping
import org.springframework.web.util.ContentCachingResponseWrapper
import java.net.URI
import java.util.Collections
import java.util.Enumeration

/**
 * links-forms on Spring MVC. Every answer says it varies by what a client asks for. An answer to a
 * client that asks for forms is held until the handler has written it, then given its forms.
 */
class LinksFormsServletFilter(
    private val forms: LinksForms,
    private val asking: Asking,
    private val lone: LoneTemplate = LoneTemplate.REL,
) : OncePerRequestFilter() {
    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        response.addHeader(HttpHeaders.VARY, VARY)
        val accept = request.getHeaders(HttpHeaders.ACCEPT).toList()
        val asks = asking.forms(accept, request.getHeaders(ACCEPT_PROFILE).toList())
        val templates = !asks && asking.halForms(accept)
        if (!asks && !templates) {
            chain.doFilter(request, response)
            return
        }
        val held = ContentCachingResponseWrapper(response)
        // A client asking for HAL-FORMS gets the handler's HAL, rewritten: the handler need not speak HAL-FORMS.
        chain.doFilter(if (templates) AcceptingHal(request) else request, held)
        rewrite(request, held, templates)
        held.copyBodyToResponse()
    }

    private fun rewrite(request: HttpServletRequest, held: ContentCachingResponseWrapper, templates: Boolean) {
        val path = request.requestURI.removePrefix(request.contextPath)
        val contentType = held.contentType?.takeIf { forms.takes(it, request.method, path) } ?: return
        val origin = URI(request.scheme, null, request.serverName, request.serverPort, "/", null, null)
        val here = Here(origin, request.contextPath)
        val bytes = held.contentAsByteArray
        val rewritten = (if (templates) forms.templates(bytes, here, lone) else forms.rewrite(bytes, here)) ?: return
        held.resetBuffer()
        if (templates) {
            held.contentType = HAL_FORMS
        } else {
            held.contentType = forms.contentType(contentType)
            held.addHeader(HttpHeaders.LINK, forms.profileLink)
        }
        held.outputStream.write(rewritten)
    }

    /** The request as the handler sees it when a client asks for HAL-FORMS: asking for HAL. */
    private class AcceptingHal(request: HttpServletRequest) : HttpServletRequestWrapper(request) {
        override fun getHeader(name: String): String? =
            if (name.equals(HttpHeaders.ACCEPT, ignoreCase = true)) HAL else super.getHeader(name)

        override fun getHeaders(name: String): Enumeration<String> =
            if (name.equals(HttpHeaders.ACCEPT, ignoreCase = true)) {
                Collections.enumeration(listOf(HAL))
            } else {
                super.getHeaders(name)
            }
    }

    companion object {
        const val VARY = "Accept, Accept-Profile"
        const val ACCEPT_PROFILE = "Accept-Profile"
        const val HAL = "application/hal+json"

        /** The request mappings of a Spring MVC handler mapping. */
        fun mappings(mapping: RequestMappingInfoHandlerMapping): List<Mapping> =
            mapping.handlerMethods.map { (info, handler) ->
                Mapping(
                    info.patternValues.mapNotNull(Mapping::pattern),
                    Mapping.methods(info.methodsCondition.methods),
                    handler,
                    info.consumesCondition.consumableMediaTypes,
                )
            }
    }
}

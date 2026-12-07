package linksforms.reactive

import linksforms.Asking
import linksforms.HAL_FORMS
import linksforms.Here
import linksforms.LinksForms
import linksforms.LoneTemplate
import linksforms.spring.Mapping
import org.reactivestreams.Publisher
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.core.io.buffer.DataBufferUtils
import org.springframework.http.HttpHeaders
import org.springframework.http.server.reactive.ServerHttpResponse
import org.springframework.http.server.reactive.ServerHttpResponseDecorator
import org.springframework.web.reactive.result.method.RequestMappingInfoHandlerMapping
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import org.springframework.web.util.UriComponentsBuilder
import reactor.core.publisher.Mono

/**
 * links-forms on Spring WebFlux. Every answer says it varies by what a client asks for. An answer to a
 * client that asks for forms is joined into one buffer when the handler writes it, then given its forms.
 */
class LinksFormsWebFilter(
    private val forms: LinksForms,
    private val asking: Asking,
    private val lone: LoneTemplate = LoneTemplate.REL,
) : WebFilter {
    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val request = exchange.request
        exchange.response.headers.add(HttpHeaders.VARY, VARY)
        // By name, not as a Map: Spring 7's HttpHeaders is no longer one, so Map's get(Object) is gone there.
        val accept = request.headers.getValuesAsList(HttpHeaders.ACCEPT)
        val asks = asking.forms(accept, request.headers.getValuesAsList(ACCEPT_PROFILE))
        val templates = !asks && asking.halForms(accept)
        if (!asks && !templates) return chain.filter(exchange)
        val origin = UriComponentsBuilder.fromUri(request.uri).replacePath("/").replaceQuery(null).build().toUri()
        val here = Here(origin, request.path.contextPath().value())
        val asked = Asked(request.method.name(), request.path.pathWithinApplication().value(), templates, lone)
        val mutated = exchange.mutate().response(WithForms(exchange.response, forms, here, asked))
        // A client asking for HAL-FORMS gets the handler's HAL, rewritten: the handler need not speak HAL-FORMS.
        if (templates) mutated.request { it.headers { headers -> headers.set(HttpHeaders.ACCEPT, HAL) } }
        return chain.filter(mutated.build())
    }

    companion object {
        const val VARY = "Accept, Accept-Profile"
        const val ACCEPT_PROFILE = "Accept-Profile"
        const val HAL = "application/hal+json"

        /** The request mappings of a Spring WebFlux handler mapping. */
        fun mappings(mapping: RequestMappingInfoHandlerMapping): List<Mapping> =
            mapping.handlerMethods.map { (info, handler) ->
                Mapping(
                    info.patternsCondition.patterns.toList(),
                    Mapping.methods(info.methodsCondition.methods),
                    handler,
                    info.consumesCondition.consumableMediaTypes,
                )
            }
    }
}

/**
 * The request an answer is to: its method, its path within the service, whether it asks for HAL-FORMS, and how
 * a lone template is keyed.
 */
private class Asked(val method: String, val path: String, val templates: Boolean, val lone: LoneTemplate)

private class WithForms(
    response: ServerHttpResponse,
    private val forms: LinksForms,
    private val here: Here,
    private val asked: Asked,
) : ServerHttpResponseDecorator(response) {
    override fun writeWith(body: Publisher<out DataBuffer>): Mono<Void> {
        val contentType = headers.contentType?.toString()?.takeIf { forms.takes(it, asked.method, asked.path) }
            ?: return super.writeWith(body)
        return DataBufferUtils.join(body).flatMap { joined ->
            val bytes = ByteArray(joined.readableByteCount()).also { joined.read(it) }
            DataBufferUtils.release(joined)
            val rewritten = if (asked.templates) {
                forms.templates(bytes, here, asked.lone)
            } else {
                forms.rewrite(bytes, here)
            }
            if (rewritten != null) named(contentType, rewritten.size)
            write(rewritten ?: bytes)
        }
    }

    private fun named(contentType: String, size: Int) {
        if (asked.templates) {
            headers.set(HttpHeaders.CONTENT_TYPE, HAL_FORMS)
        } else {
            headers.set(HttpHeaders.CONTENT_TYPE, forms.contentType(contentType))
            headers.add(HttpHeaders.LINK, forms.profileLink)
        }
        headers.contentLength = size.toLong()
    }

    private fun write(bytes: ByteArray): Mono<Void> = super.writeWith(Mono.just(bufferFactory().wrap(bytes)))
}

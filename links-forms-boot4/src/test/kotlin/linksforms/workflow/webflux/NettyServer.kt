package linksforms.workflow.webflux

import org.springframework.boot.reactor.netty.NettyReactiveWebServerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** The WebFlux service on Netty, from where Spring Boot 4 keeps the class. */
@Configuration(proxyBeanMethods = false)
class NettyServer {
    @Bean
    fun netty() = NettyReactiveWebServerFactory()
}

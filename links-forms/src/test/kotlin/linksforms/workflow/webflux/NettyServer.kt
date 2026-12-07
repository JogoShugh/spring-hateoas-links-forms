package linksforms.workflow.webflux

import org.springframework.boot.web.embedded.netty.NettyReactiveWebServerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * The features' classpath has Tomcat too, for the MVC service; the WebFlux one runs on Netty, where
 * WebFlux usually does. Spring Boot 4 moved the class, so links-forms-boot4 has its own.
 */
@Configuration(proxyBeanMethods = false)
class NettyServer {
    @Bean
    fun netty() = NettyReactiveWebServerFactory()
}

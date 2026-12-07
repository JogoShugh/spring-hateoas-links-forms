package linksforms

/**
 * Keeps an act out of the MCP door (links-forms-mcp): look doesn't list it, and act refuses it before sending.
 * Its form stays for HTTP clients, and its link stays, since that is the service's to give. On a handler method,
 * or on a controller for all its handlers. This is not access control: protect an act with Spring Security.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class NoMcp

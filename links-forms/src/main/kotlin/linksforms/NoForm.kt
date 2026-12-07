package linksforms

/**
 * Keeps an act out of forms: on a handler method, that act; on a controller class, every act it handles.
 *
 * The link stays. Which links a resource carries is the service's to decide; a client that asks for forms
 * is only not told how to follow this one. This is not access control: a client can still send the
 * request. Protect an act with Spring Security.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class NoForm

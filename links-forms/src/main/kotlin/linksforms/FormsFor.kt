package linksforms

/**
 * Opts a handler's answers of these media types in to forms, or every handler's in a controller, such as
 * `@FormsFor(MediaType.APPLICATION_JSON_VALUE)`. Any media type can be named, a service's own included.
 *
 * An answer sent as `application/hal+json` says it is HAL, and gets forms when a client asks. An answer of
 * another type, plain `application/json` among them, doesn't say so, and a `_links` key there may mean
 * something else. It gets forms only when the service opts in: by this annotation, or by the
 * `linksforms.media-types` setting. A path that setting excludes for the type stays out, marked or not.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class FormsFor(vararg val value: String)

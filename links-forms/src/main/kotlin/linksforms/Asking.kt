package linksforms

/**
 * Whether a request asks for forms in [profile]: by naming it in `Accept-Profile`, or in the profile
 * parameter of an `Accept` media type (RFC 6906). A request that names it nowhere gets the service's
 * own answer, untouched.
 */
class Asking(private val profile: String, private val halFormsEnabled: Boolean = true) {
    /**
     * Whether a request asks for HAL-FORMS, by its media type in `Accept`, and links-forms answers it. HAL-FORMS
     * names no profile: its media type says it.
     */
    fun halForms(accept: List<String>): Boolean =
        halFormsEnabled && entries(accept).any { (value, parameters) -> value == HAL_FORMS && accepted(parameters) }

    fun forms(accept: List<String>, acceptProfile: List<String>): Boolean =
        entries(acceptProfile).any { (value, parameters) -> value.trim('<', '>') == profile && accepted(parameters) } ||
            entries(accept).any { (_, parameters) ->
                profile in parameters["profile"].orEmpty().split(' ') && accepted(parameters)
            }

    /** Each comma-separated entry of [headers]: its value, and its parameters by lowercase name. */
    private fun entries(headers: List<String>): List<Pair<String, Map<String, String>>> =
        headers.flatMap { it.split(',') }.map { entry ->
            val parts = entry.split(';').map(String::trim)
            parts.first() to parts.drop(1).associate {
                it.substringBefore('=').trim().lowercase() to it.substringAfter('=', "").trim().trim('"')
            }
        }

    private fun accepted(parameters: Map<String, String>): Boolean = (parameters["q"]?.toDoubleOrNull() ?: 1.0) > 0
}

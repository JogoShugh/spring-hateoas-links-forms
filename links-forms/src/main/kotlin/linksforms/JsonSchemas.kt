package linksforms

import com.fasterxml.jackson.databind.node.ObjectNode
import com.github.victools.jsonschema.generator.OptionPreset
import com.github.victools.jsonschema.generator.SchemaGenerator
import com.github.victools.jsonschema.generator.SchemaGeneratorConfigBuilder
import com.github.victools.jsonschema.generator.SchemaVersion
import com.github.victools.jsonschema.module.jackson.JacksonModule
import com.github.victools.jsonschema.module.jakarta.validation.JakartaValidationModule
import com.github.victools.jsonschema.module.jakarta.validation.JakartaValidationOption
import java.lang.reflect.Type
import java.util.concurrent.ConcurrentHashMap

/**
 * The JSON Schema of a type a handler reads, in the draft upstream HAL Schema Forms names (2019-09).
 * Property names are Jackson's, as the service reads them; limits are Jakarta Validation's, as the
 * service checks them. Each type is generated once.
 */
class JsonSchemas : (Type) -> ObjectNode {
    private val generator = SchemaGenerator(
        SchemaGeneratorConfigBuilder(SchemaVersion.DRAFT_2019_09, OptionPreset.PLAIN_JSON)
            .with(JacksonModule())
            .with(JakartaValidationModule(JakartaValidationOption.NOT_NULLABLE_FIELD_IS_REQUIRED))
            .build(),
    )
    private val generated = ConcurrentHashMap<Type, ObjectNode>()

    override fun invoke(type: Type): ObjectNode =
        generated.computeIfAbsent(type) { generator.generateSchema(it) }.deepCopy()
}

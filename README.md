# spring-hateoas-links-forms

Forms beside the links a HAL service on Spring already returns, for a client that asks for them.
The forms follow upstream [HAL Schema Forms](https://github.com/jbadeau/hal-schema-forms); a client
that asks for HAL-FORMS gets templates instead.

| Module | What it is |
|---|---|
| [links-forms](links-forms) | The library: one jar, Spring MVC or WebFlux, Spring Boot 3 or 4, Java 21+. |
| [links-forms-boot4](links-forms-boot4) | The same jar and the same scenarios, run in a Spring Boot 4 service. |
| [links-forms-mcp](links-forms-mcp) | The MCP door: two tools, look and act, over the same links and forms. |

## Build and Test

```sh
./gradlew check
```

Each module's `src/test/resources/features` holds the scenarios. Read them as the specification.

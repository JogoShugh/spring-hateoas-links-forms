Feature: Schemas from springdoc, for a service that already publishes OpenAPI
  A service that documents its API with springdoc has already said what each act takes: descriptions,
  examples, limits, types it shares between bodies. With springdoc on its classpath, a form's schema is
  springdoc's schema for that act's body, so a client is told what the service's Swagger UI tells a person.

  A form's schema stands alone. Every type the body reaches goes in the schema's own $defs, and no pointer
  leaves it. springdoc writes OpenAPI 3.0 or 3.1; either way the form's schema is JSON Schema 2019-09, as
  HAL Schema Forms asks.

  The workflow service documents two acts with springdoc. Escalating a run sends a reason, an optional note,
  and two contacts of one type. Commenting on a run sends a comment whose replies are comments too.

  Scenario Outline: A form carries what springdoc says of its act
    Given the workflow service on <stack>, configured with:
      | springdoc.api-docs.version | <openapi> |
    When a client reads "/runs/1" asking for forms
    Then the "escalate" form of the run has a schema that says:
      | pointer                                   | value                                                               |
      | /$schema                                  | https://json-schema.org/draft/2019-09/schema                        |
      | /title                                    | Escalate a run                                                      |
      | /description                              | Ask another team for help. Only an unfinished run can be escalated. |
      | /required/0                               | reason                                                              |
      | /properties/reason/description            | Why the run needs help                                              |
      | /properties/reason/examples/0             | unit-tests keeps failing                                            |
      | /properties/to/$ref                       | #/$defs/Contact                                                     |
      | /properties/cc/$ref                       | #/$defs/Contact                                                     |
      | /$defs/Contact/properties/team/examples/0 | build-infra                                                         |
    And no form in the answer points outside its own schema

    Examples:
      | stack   | openapi     |
      | MVC     | openapi_3_0 |
      | MVC     | openapi_3_1 |
      | WebFlux | openapi_3_0 |
      | WebFlux | openapi_3_1 |

  Scenario Outline: A form's schema checks a nested body as springdoc describes it
    A reply with no text breaks the comment type the replies point back to. A contact named by a number
    breaks the one contact type both contacts share. The note may be null, as springdoc says.

    Given the workflow service on <stack>, configured with:
      | springdoc.api-docs.version | <openapi> |
    When a client reads "/runs/1" asking for forms
    Then the "<form>" form of the run is titled "<title>"
    And the "<form>" form of the run <verdict> the body '<body>'

    Examples:
      | stack   | openapi     | form     | title            | body                                                       | verdict |
      | MVC     | openapi_3_0 | comment  | Comment on a run | {"text":"flaky","replies":[{"text":"seen it","replies":[]}]} | accepts |
      | MVC     | openapi_3_0 | comment  | Comment on a run | {"text":"flaky","replies":[{"replies":[]}]}                | refuses |
      | MVC     | openapi_3_1 | comment  | Comment on a run | {"text":"flaky","replies":[{"replies":[]}]}                | refuses |
      | MVC     | openapi_3_0 | escalate | Escalate a run   | {"reason":"stuck","note":null}                             | accepts |
      | MVC     | openapi_3_1 | escalate | Escalate a run   | {"reason":"stuck","note":null}                             | accepts |
      | MVC     | openapi_3_0 | escalate | Escalate a run   | {"reason":"stuck","cc":{"name":5}}                         | refuses |
      | WebFlux | openapi_3_0 | comment  | Comment on a run | {"text":"flaky","replies":[{"text":"seen it","replies":[]}]} | accepts |
      | WebFlux | openapi_3_0 | comment  | Comment on a run | {"text":"flaky","replies":[{"replies":[]}]}                | refuses |
      | WebFlux | openapi_3_1 | comment  | Comment on a run | {"text":"flaky","replies":[{"replies":[]}]}                | refuses |
      | WebFlux | openapi_3_0 | escalate | Escalate a run   | {"reason":"stuck","note":null}                             | accepts |
      | WebFlux | openapi_3_1 | escalate | Escalate a run   | {"reason":"stuck","note":null}                             | accepts |
      | WebFlux | openapi_3_0 | escalate | Escalate a run   | {"reason":"stuck","cc":{"name":5}}                         | refuses |

  Scenario Outline: An act that takes no body still carries what springdoc says of it
    Discarding a run sends nothing, so its form's schema is an empty object. springdoc documents the act all
    the same, and its form is titled and described as springdoc says. With discard's method named, the run
    offers it.

    Given the workflow service on <stack>, configured with:
      | linksforms.methods.discard | DELETE |
    When a client reads "/runs/1" asking for forms
    Then the "discard" form of the run has a schema that says:
      | pointer               | value                                           |
      | /title                | Discard a run                                   |
      | /description          | Throw the run away, with its steps and its log. |
      | /type                 | object                                          |
      | /additionalProperties | false                                           |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: Where springdoc says nothing, or the service turns it off, the schema is generated
    The reassign handler is hidden from springdoc with @Hidden, so springdoc lists no reassign act. Its form,
    and every form once linksforms.schemas is generated, has the schema links-forms generates from the type
    the handler reads, with Jakarta Validation's limits.

    Given the workflow service on <stack>, configured with:
      | linksforms.schemas | <schemas> |
    When a client reads "/runs/1" asking for forms
    Then the "<form>" form of the run has a schema that says:
      | pointer                       | value |
      | /properties/<field>/minLength | 1     |
    And the "<form>" form of the run has no title

    Examples:
      | stack   | schemas   | form     | field  |
      | MVC     | springdoc | reassign | owner  |
      | MVC     | generated | escalate | reason |
      | WebFlux | springdoc | reassign | owner  |
      | WebFlux | generated | escalate | reason |

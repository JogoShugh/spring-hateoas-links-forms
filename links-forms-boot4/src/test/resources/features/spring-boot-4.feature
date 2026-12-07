Feature: The same jar on Spring Boot 4
  links-forms is built against Spring Boot 3. A service on Spring Boot 4 (Spring Framework 7,
  Spring HATEOAS 3) adds the same jar, on MVC or on WebFlux, and its clients get the same
  answers: unchanged when they don't ask, with forms when they do.

  The workflow service is the one links-forms' own features read, built here on Spring Boot 4.

  Scenario Outline: A client that doesn't ask gets the answer unchanged, on Spring Boot 4
    Given the workflow service on <stack>
    When a client reads "/runs/1" without asking for forms
    Then the answer has no forms anywhere
    And the answer names no profile

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: Each step offers forms for the acts its state allows, on Spring Boot 4
    Given the workflow service on <stack>
    When a client reads "/runs/1" asking for forms
    Then the steps offer these forms:
      | step       | form    | method | target                           |
      | unit-tests | restart | POST   | /runs/1/steps/unit-tests/restart |
      | lint       | cancel  | POST   | /runs/1/steps/lint/cancel        |
    And step "checkout" offers no forms
    And its "profile" link is "https://github.com/jbadeau/hal-schema-forms"

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: Acts kept out by annotation or by setting get no form, on Spring Boot 4
    Given the workflow service on <stack>, configured with:
      | linksforms.exclude.operations | POST /runs/{id}/assignment |
    When a client reads "/runs/1" asking for forms
    Then these links of the run have no form:
      | link       |
      | reassign   |
      | lock       |
      | prioritize |
    And these links of step "unit-tests" have no form:
      | link |
      | skip |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A form says what its act takes, on Spring Boot 4
    Given the workflow service on <stack>
    When a client reads "/runs/1" asking for forms
    Then the run offers a "reassign" form to POST "/runs/1/assignment" as "application/json"
    And the "reassign" form of the run has a schema that says:
      | pointer                    | value  |
      | /required/0                | owner  |
      | /properties/note/maxLength | 200    |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: Plain JSON gets forms only where the service opts in, on Spring Boot 4
    Given the workflow service on <stack>, configured with:
      | <type>.paths | <paths> |
    When a client reads "<path>" as "application/json", asking for forms
    Then the answer <offers> a "<form>" form

    Examples:
      | stack   | type                                    | paths      | path                     | form     | offers        |
      | MVC     | linksforms.media-types.json              | /runs/{id} | /runs/1                  | reassign | offers        |
      | MVC     | linksforms.media-types[application/json] | /orders/** | /runs/1                  | reassign | doesn't offer |
      | MVC     | linksforms.media-types.application-json  | /orders/** | /runs/1/steps/unit-tests | restart  | offers        |
      | WebFlux | linksforms.media-types.json              | /runs/{id} | /runs/1                  | reassign | offers        |
      | WebFlux | linksforms.media-types[application/json] | /orders/** | /runs/1                  | reassign | doesn't offer |
      | WebFlux | linksforms.media-types.application-json  | /orders/** | /runs/1/steps/unit-tests | restart  | offers        |

  Scenario Outline: A form carries what springdoc 3 says of its act, on Spring Boot 4
    springdoc 3 writes OpenAPI 3.1 unless set otherwise. Either way the form's schema is JSON Schema 2019-09,
    and stands alone.

    Given the workflow service on <stack>, configured with:
      | springdoc.api-docs.version | <openapi> |
    When a client reads "/runs/1" asking for forms
    Then the "escalate" form of the run has a schema that says:
      | pointer                                   | value                                                               |
      | /$schema                                  | https://json-schema.org/draft/2019-09/schema                        |
      | /title                                    | Escalate a run                                                      |
      | /description                              | Ask another team for help. Only an unfinished run can be escalated. |
      | /properties/reason/examples/0             | unit-tests keeps failing                                            |
      | /properties/cc/$ref                       | #/$defs/Contact                                                     |
      | /$defs/Contact/properties/team/examples/0 | build-infra                                                         |
    And no form in the answer points outside its own schema
    And the "escalate" form of the run accepts the body '{"reason":"stuck","note":null}'
    And the "comment" form of the run refuses the body '{"text":"flaky","replies":[{"replies":[]}]}'

    Examples:
      | stack   | openapi     |
      | MVC     | openapi_3_0 |
      | MVC     | openapi_3_1 |
      | WebFlux | openapi_3_0 |
      | WebFlux | openapi_3_1 |

  Scenario Outline: Where springdoc 3 says nothing, or is turned off, the schema is generated, on Spring Boot 4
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

  Scenario Outline: A client asking for HAL-FORMS gets the acts as templates, on Spring Boot 4
    Given the workflow service on <stack>
    When a client reads "<resource>" asking for HAL-FORMS
    Then the answer is 200 as "application/prs.hal-forms+json"
    And the answer offers these templates:
      | template | method | target   |
      | <act>    | POST   | <target> |
    And the answer offers no "<nested>" template

    Examples:
      | stack   | resource                 | act      | target                           | nested   |
      | MVC     | /runs/1/steps/unit-tests | restart  | /runs/1/steps/unit-tests/restart | skip     |
      | MVC     | /runs/1                  | reassign | /runs/1/assignment               | escalate |
      | WebFlux | /runs/1/steps/unit-tests | restart  | /runs/1/steps/unit-tests/restart | skip     |
      | WebFlux | /runs/1                  | reassign | /runs/1/assignment               | comment  |

  Scenario Outline: A media type links-forms doesn't know stops the service, on Spring Boot 4
    When the workflow service starts on <stack>, configured with:
      | linksforms.media-types.jsno.paths | /** |
    Then it fails to start, naming "jsno"

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

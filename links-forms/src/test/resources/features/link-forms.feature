Feature: Forms beside the links a resource offers now
  A service built on stock Spring HATEOAS already decides which links a resource carries in the
  state it is in. With links-forms on its classpath, a client that asks for HAL Schema Forms also
  gets a form beside each link that leads to an act: its method, its target, and the JSON Schema
  of what to send. A client that doesn't ask gets the answer the service always gave.

  The forms follow upstream HAL Schema Forms, https://github.com/jbadeau/hal-schema-forms. The
  workflow service below is stock Spring, once on MVC and once on WebFlux. Its code names no form
  and knows nothing of links-forms: run 1 has a step that failed and a step still running, and
  run 2 has finished.

  Scenario Outline: A client that doesn't ask gets the answer unchanged
    Given the workflow service on <stack>
    When a client reads "/runs/1" without asking for forms
    Then the answer has no forms anywhere
    And the answer names no profile
    And the answer has these headers:
      | header | value          |
      | Vary   | Accept-Profile |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: Each step offers forms for the acts its state allows
    A client asks by Accept-Profile, or by the profile parameter of Accept. It asks for HAL as well:
    stock WebFlux answers a client that names no media type with plain JSON, which gets no forms
    unless the service opts in.

    Given the workflow service on <stack>
    When a client reads "/runs/1" with these headers:
      | Accept         | <accept>  |
      | Accept-Profile | <profile> |
    Then the steps offer these forms:
      | step       | form    | method | target                           |
      | unit-tests | restart | POST   | /runs/1/steps/unit-tests/restart |
      | lint       | cancel  | POST   | /runs/1/steps/lint/cancel        |
    And step "checkout" offers no forms

    Examples:
      | stack   | accept                                                                     | profile                                       |
      | MVC     | application/hal+json                                                       | <https://github.com/jbadeau/hal-schema-forms> |
      | MVC     | application/hal+json;profile="https://github.com/jbadeau/hal-schema-forms" |                                               |
      | WebFlux | application/hal+json                                                       | <https://github.com/jbadeau/hal-schema-forms> |
      | WebFlux | application/hal+json;profile="https://github.com/jbadeau/hal-schema-forms" |                                               |

  Scenario Outline: The answer says which profile its forms follow
    Given the workflow service on <stack>
    When a client reads "/runs/1" asking for forms
    Then the answer has these headers:
      | header       | value                                                                      |
      | Content-Type | application/hal+json;profile="https://github.com/jbadeau/hal-schema-forms" |
      | Vary         | Accept-Profile                                                             |
    And its Link header names "https://github.com/jbadeau/hal-schema-forms" as its profile
    And its "profile" link is "https://github.com/jbadeau/hal-schema-forms"

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A form says what its act takes, from the type the handler reads
    Given the workflow service on <stack>
    When a client reads "/runs/1" asking for forms
    Then the run offers a "reassign" form to POST "/runs/1/assignment" as "application/json"
    And the "reassign" form of the run has a schema that says:
      | pointer                    | value  |
      | /type                      | object |
      | /required/0                | owner  |
      | /properties/owner/type     | string |
      | /properties/note/type      | string |
      | /properties/note/maxLength | 200    |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: An act that takes no body gets a form that sends nothing
    Given the workflow service on <stack>
    When a client reads "/runs/1" asking for forms
    Then the "restart" form of step "unit-tests" has a schema that says:
      | pointer               | value  |
      | /type                 | object |
      | /additionalProperties | false  |
    And the "restart" form of step "unit-tests" names the content type "application/json"

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A link to something to read, or to another service, gets no form
    Given the workflow service on <stack>
    When a client reads "/runs/1" asking for forms
    Then these links of the run have no form:
      | link    |
      | self    |
      | log     |
      | docs    |
      | discard |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A target that answers more than one act gets a form only when the service says which
    The run's "discard" link and its "self" link have the same target, which answers GET and
    DELETE. Nothing in the code says which one "discard" means, so a setting says it.

    Given the workflow service on <stack>, configured with:
      | linksforms.methods.discard | DELETE |
    When a client reads "/runs/1" asking for forms
    Then the run offers a "discard" form to DELETE "/runs/1"
    And the "discard" form of the run names no content type
    And these links of the run have no form:
      | link |
      | self |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: An act whose handler is marked @NoForm keeps its link but gets no form
    The step's "skip" handler is marked @NoForm: the team keeps skipping a step for people who
    know what it does. The service still decides when a step offers "skip". links-forms only
    leaves out how to follow it.

    Given the workflow service on <stack>
    When a client reads "/runs/1" asking for forms
    Then these links of step "unit-tests" have no form:
      | link |
      | skip |
    And the steps offer these forms:
      | step       | form    | method | target                           |
      | unit-tests | restart | POST   | /runs/1/steps/unit-tests/restart |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A controller marked @NoForm gets no form for any of its acts
    The run's "lock" and "prioritize" links lead to an admin controller marked @NoForm.

    Given the workflow service on <stack>
    When a client reads "/runs/1" asking for forms
    Then these links of the run have no form:
      | link       |
      | lock       |
      | prioritize |
    And the run offers a "reassign" form to POST "/runs/1/assignment"

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A setting keeps an act out of forms, by rel or by operation
    An operation is a method and a path pattern, written the way the controller maps it. A list
    is separated by commas. The link stays: it is the service's to give.

    Given the workflow service on <stack>, configured with:
      | <setting> | <value> |
    When a client reads "/runs/1" asking for forms
    Then these links of the run have no form:
      | link     |
      | reassign |
    And the steps offer these forms:
      | step       | form    | method | target                           |
      | unit-tests | restart | POST   | /runs/1/steps/unit-tests/restart |
      | lint       | cancel  | POST   | /runs/1/steps/lint/cancel        |

    Examples:
      | stack   | setting                      | value                                      |
      | MVC     | linksforms.exclude.rels       | reassign                                   |
      | MVC     | linksforms.exclude.operations | POST /runs/{id}/assignment                 |
      | MVC     | linksforms.exclude.operations | DELETE /runs/{id}, POST /runs/*/assignment |
      | WebFlux | linksforms.exclude.rels       | reassign                                   |
      | WebFlux | linksforms.exclude.operations | POST /runs/{id}/assignment                 |
      | WebFlux | linksforms.exclude.operations | DELETE /runs/{id}, POST /runs/*/assignment |

  Scenario Outline: Naming the method a rel means doesn't bring back a form that @NoForm keeps out
    Settings only keep acts out. No setting brings back an act an annotation keeps out.

    Given the workflow service on <stack>, configured with:
      | linksforms.methods.skip | POST |
    When a client reads "/runs/1" asking for forms
    Then these links of step "unit-tests" have no form:
      | link |
      | skip |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A finished run offers no forms
    Given the workflow service on <stack>
    When a client reads "/runs/2" asking for forms
    Then the answer has no forms anywhere
    And its "profile" link is "https://github.com/jbadeau/hal-schema-forms"

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: Acting through a form changes what the resource offers next
    Given the workflow service on <stack>
    And a client has restarted step "unit-tests" of run "1" through its form
    When a client reads "/runs/1" asking for forms
    Then the steps offer these forms:
      | step       | form   | method | target                          |
      | unit-tests | cancel | POST   | /runs/1/steps/unit-tests/cancel |
      | lint       | cancel | POST   | /runs/1/steps/lint/cancel       |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: An answer that isn't HAL is left as the service wrote it
    Given the workflow service on <stack>
    When a client reads "/runs/1/log" as plain text, asking for forms
    Then the answer is plain text:
      """
      checkout: ok
      unit-tests: 3 failed
      """

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: An answer sent as plain JSON gets no forms unless the service opts in
    Plain application/json doesn't say it is HAL, and a "_links" key there may mean something
    else. So only application/hal+json gets forms, unless the service opts in.

    Given the workflow service on <stack>
    When a client reads "/runs/1" as "application/json", asking for forms
    Then the answer has no forms anywhere
    And the answer names no profile
    And the answer has these headers:
      | header       | value            |
      | Content-Type | application/json |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A service that sends HAL as plain JSON opts in by media type and path pattern
    A media type is named the way Spring names it: "json" or "application-json" for
    MediaType.APPLICATION_JSON. Any type can be written whole, in brackets. Path patterns are
    written the way a controller maps them, separated by commas. Every answer is "/**", and even
    that must be written. An excluded pattern wins over an included one.

    Given the workflow service on <stack>, configured with:
      | <type>.paths         | <paths>   |
      | <type>.exclude-paths | <exclude> |
    When a client reads "/runs/1" as "application/json", asking for forms
    Then the steps offer these forms:
      | step       | form    | method | target                           |
      | unit-tests | restart | POST   | /runs/1/steps/unit-tests/restart |
      | lint       | cancel  | POST   | /runs/1/steps/lint/cancel        |
    And the answer has these headers:
      | header       | value                                                                  |
      | Content-Type | application/json;profile="https://github.com/jbadeau/hal-schema-forms" |

    Examples:
      | stack   | type                                    | paths                | exclude     |
      | MVC     | linksforms.media-types.json              | /**                  | /admin/**   |
      | MVC     | linksforms.media-types.application-json  | /runs/{id}           | /admin/**   |
      | MVC     | linksforms.media-types[application/json] | /orders/**, /runs/** | /runs/*/log |
      | WebFlux | linksforms.media-types.json              | /**                  | /admin/**   |
      | WebFlux | linksforms.media-types.application-json  | /runs/{id}           | /admin/**   |
      | WebFlux | linksforms.media-types[application/json] | /orders/**, /runs/** | /runs/*/log |

  Scenario Outline: A plain JSON answer outside the opted-in paths gets no forms
    Given the workflow service on <stack>, configured with:
      | linksforms.media-types.json.paths         | <paths>   |
      | linksforms.media-types.json.exclude-paths | <exclude> |
    When a client reads "/runs/1" as "application/json", asking for forms
    Then the answer has no forms anywhere
    And the answer names no profile

    Examples:
      | stack   | paths      | exclude    |
      | MVC     | /orders/** | /admin/**  |
      | MVC     | /**        | /runs/{id} |
      | MVC     | /runs/**   | /runs/1    |
      | WebFlux | /orders/** | /admin/**  |
      | WebFlux | /**        | /runs/{id} |
      | WebFlux | /runs/**   | /runs/1    |

  Scenario Outline: HAL gets forms on every path unless the service narrows it
    Given the workflow service on <stack>, configured with:
      | <setting> | <value> |
    When a client reads "/runs/1" asking for forms
    Then the answer has no forms anywhere

    Examples:
      | stack   | setting                                                   | value      |
      | MVC     | linksforms.media-types.hal-json.exclude-paths              | /runs/{id} |
      | MVC     | linksforms.media-types.hal-json.paths                      | /orders/** |
      | MVC     | linksforms.media-types[application/hal+json].exclude-paths | /runs/**   |
      | WebFlux | linksforms.media-types.hal-json.exclude-paths              | /runs/{id} |
      | WebFlux | linksforms.media-types.hal-json.paths                      | /orders/** |
      | WebFlux | linksforms.media-types[application/hal+json].exclude-paths | /runs/**   |

  Scenario Outline: A media type links-forms doesn't know stops the service at startup
    A misspelt name never quietly turns forms off.

    When the workflow service starts on <stack>, configured with:
      | linksforms.media-types.jsno.paths | /** |
    Then it fails to start, naming "jsno"

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A handler marked @FormsFor a media type opts its answers of that type in
    The step handler is marked @FormsFor(MediaType.APPLICATION_JSON_VALUE); the run handler is not.
    A controller can be marked too, for all its handlers. An excluded path still wins.

    Given the workflow service on <stack>, configured with:
      | linksforms.media-types.json.exclude-paths | <exclude> |
    When a client reads "/runs/1/steps/unit-tests" as "application/json", asking for forms
    Then the answer <offers> a "restart" form

    Examples:
      | stack   | exclude          | offers        |
      | MVC     | /admin/**        | offers        |
      | MVC     | /runs/*/steps/** | doesn't offer |
      | WebFlux | /admin/**        | offers        |
      | WebFlux | /runs/*/steps/** | doesn't offer |

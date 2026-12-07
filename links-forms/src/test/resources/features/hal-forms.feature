Feature: HAL-FORMS templates too, for a client that asks for them
  HAL-FORMS is the other common way to say how to follow a link. A client asks for it by media type,
  application/prs.hal-forms+json, and reads each act as a template in _templates: a method, a target, and
  flat properties. Spring HATEOAS clients read it, and so do agents.

  A client that asks for HAL-FORMS gets the same acts a client asking for HAL Schema Forms gets: the same
  rules, the same opt-outs, the same schemas. The handler still writes HAL, so a service that never turned
  HAL-FORMS on answers that client all the same. Templates go at the top of the answer, as the HAL-FORMS
  spec places them, keyed by rel.

  Scenario Outline: A client asking for HAL-FORMS gets a template for each act the step's state allows
    The step handlers write HAL with stock Spring HATEOAS, which has HAL-FORMS off. Turned off in links-forms
    too, the service refuses the client as it always did.

    Given the workflow service on <stack>, configured with:
      | linksforms.hal-forms.enabled | <enabled> |
    When a client reads "<step>" asking for HAL-FORMS
    Then the answer is <status> as "<type>"
    And the answer offers these templates:
      | template | method | target   |
      | <act>    | POST   | <target> |

    Examples:
      | stack   | enabled | step                     | status | type                           | act     | target                           |
      | MVC     | true    | /runs/1/steps/unit-tests | 200    | application/prs.hal-forms+json | restart | /runs/1/steps/unit-tests/restart |
      | MVC     | true    | /runs/1/steps/lint       | 200    | application/prs.hal-forms+json | cancel  | /runs/1/steps/lint/cancel        |
      | WebFlux | true    | /runs/1/steps/unit-tests | 200    | application/prs.hal-forms+json | restart | /runs/1/steps/unit-tests/restart |
      | WebFlux | true    | /runs/1/steps/lint       | 200    | application/prs.hal-forms+json | cancel  | /runs/1/steps/lint/cancel        |

  Scenario Outline: With HAL-FORMS turned off, a client asking for it gets what the service always gave
    Stock Spring HATEOAS refuses that client on WebFlux, and answers it with plain JSON on MVC. Either way,
    links-forms adds nothing.

    Given the workflow service on <stack>, configured with:
      | linksforms.hal-forms.enabled | false |
    When a client reads "/runs/1/steps/unit-tests" asking for HAL-FORMS
    Then the answer has no templates at all

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A resource with no act it allows now has an empty set of templates
    The HAL-FORMS spec makes _templates a required part of the document, so it is there with nothing in it.

    Given the workflow service on <stack>
    When a client reads "<resource>" asking for HAL-FORMS
    Then the answer offers no templates

    Examples:
      | stack   | resource                 |
      | MVC     | /runs/2                  |
      | MVC     | /runs/1/steps/checkout   |
      | WebFlux | /runs/2                  |
      | WebFlux | /runs/1/steps/checkout   |

  Scenario Outline: A template's properties say what its act takes
    Reassign's body holds a required owner, not blank, and a note of at most 200 characters.

    Given the workflow service on <stack>
    When a client reads "/runs/1" asking for HAL-FORMS
    Then the "reassign" template has these properties:
      | name  | attribute | value |
      | owner | required  | true  |
      | owner | minLength | 1     |
      | owner | type      | text  |
      | note  | maxLength | 200   |

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: An act whose body nests gets no template
    Flat properties can't say a contact inside the body, or a reply inside a comment. A template that left
    them out would send an incomplete body, so there is none. A client that asks for HAL Schema Forms still
    gets the whole schema (springdoc.feature).

    Given the workflow service on <stack>
    When a client reads "/runs/1" asking for HAL-FORMS
    Then the answer offers no "<act>" template
    And the run has a "<act>" link

    Examples:
      | stack   | act      |
      | MVC     | escalate |
      | MVC     | comment  |
      | WebFlux | escalate |
      | WebFlux | comment  |

  Scenario Outline: Acts kept out of forms are kept out of templates
    Given the workflow service on <stack>
    When a client reads "<resource>" asking for HAL-FORMS
    Then the answer offers no "<act>" template

    Examples:
      | stack   | resource                 | act        |
      | MVC     | /runs/1                  | lock       |
      | MVC     | /runs/1/steps/unit-tests | skip       |
      | WebFlux | /runs/1                  | prioritize |
      | WebFlux | /runs/1/steps/unit-tests | skip       |

  Scenario Outline: An answer that already has templates is left as the service wrote it
    The run's card is written by hand, with its own default template.

    Given the workflow service on <stack>
    When a client reads "/runs/1/card" asking for HAL-FORMS
    Then the answer's templates are exactly "default"

    Examples:
      | stack   |
      | MVC     |
      | WebFlux |

  Scenario Outline: A lone template is keyed by its rel, or by "default" as the HAL-FORMS spec suggests
    The spec says a lone template SHOULD be named "default". Keyed by its rel, a client can tell which act it
    is without reading its target. linksforms.hal-forms.lone-template chooses: rel, the default, or default.
    Several templates keep their rels whatever the setting. With discard's method named, the run offers two
    acts, reassign and discard.

    Given the workflow service on <stack>, configured with:
      | linksforms.hal-forms.lone-template | <setting> |
      | linksforms.methods.discard         | DELETE    |
    When a client reads "<resource>" asking for HAL-FORMS
    Then the answer's templates are exactly "<templates>"

    Examples:
      | stack   | setting | resource                 | templates         |
      | MVC     | rel     | /runs/1/steps/unit-tests | restart           |
      | MVC     | default | /runs/1/steps/unit-tests | default           |
      | MVC     | default | /runs/1                  | reassign, discard |
      | WebFlux | rel     | /runs/1/steps/unit-tests | restart           |
      | WebFlux | default | /runs/1/steps/unit-tests | default           |
      | WebFlux | default | /runs/1                  | reassign, discard |

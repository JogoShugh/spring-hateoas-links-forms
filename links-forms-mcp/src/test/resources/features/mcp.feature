Feature: An MCP door with two tools, look and act, that carry the service's links and forms
  A service on Spring AI's MCP server, with links-forms-mcp on its classpath and linksforms.mcp.enabled set, offers
  an agent two tools, however many operations it has. look reads a resource of the service: its state, the acts
  it offers now, its links and what it embeds. act performs one of those acts, by the name look gave it, with
  the fields its schema asks for. The method and the target come from the form, never from the model.

  The names and the result's shape are fixed, so one agent skill works on any service. The door holds nothing
  between calls, so each call names the resource.

  The workflow service below is links-forms' own, on Spring MVC, with Spring AI's MCP server beside it.

  Scenario Outline: The door is two tools, and only when the service turns it on
    Given the workflow service on MVC, configured with:
      | linksforms.mcp.enabled | <enabled> |
      | linksforms.mcp.prefix  | <prefix>  |
    When an agent lists the service's MCP tools
    Then the tools are exactly "<tools>"

    Examples:
      | enabled | prefix   | tools                       |
      | true    |          | look, act                   |
      | true    | workflow | workflow_look, workflow_act |
      | false   |          |                             |

  Scenario: look with no address starts at the service's entry point
    Given the workflow service on MVC, configured with:
      | linksforms.mcp.enabled | true    |
      | linksforms.mcp.entry   | /runs/1 |
    When an agent looks
    Then the result is resource "/runs/1" with these links:
      | rel | address     |
      | log | /runs/1/log |
    And the result embeds "steps" "/runs/1/steps/unit-tests"

  Scenario Outline: look says what a step offers in the state it is in
    Given the workflow service on MVC, configured with:
      | linksforms.mcp.enabled | true |
    When an agent looks at "<step>"
    Then the result offers exactly "<acts>"
    And the result has no outcome

    Examples:
      | step                     | acts    |
      | /runs/1/steps/unit-tests | restart |
      | /runs/1/steps/lint       | cancel  |
      | /runs/1/steps/checkout   |         |

  Scenario: look refuses an address on another service
    Given the workflow service on MVC, configured with:
      | linksforms.mcp.enabled | true |
    When an agent looks at "https://docs.example.com/workflows"
    Then the tool refuses, saying "https://docs.example.com/workflows is not on this service"

  Scenario: act performs an act the resource offers, and returns what it offers next
    Given the workflow service on MVC, configured with:
      | linksforms.mcp.enabled | true |
    When an agent acts "restart" on "/runs/1/steps/unit-tests" with '{}'
    Then the outcome is "acted"
    And the result offers exactly "cancel"

  Scenario Outline: act refuses before sending what the resource doesn't offer now, or what its schema refuses
    Given the workflow service on MVC, configured with:
      | linksforms.mcp.enabled | true |
    When an agent acts "<act>" on "<resource>" with '<fields>'
    Then the outcome is "rejected-before-sending", saying "<said>"
    And the service still has run 1 owned by "Dana Reyes"

    Examples:
      | act      | resource | fields         | said                                                    |
      | reassign | /runs/2  | {"owner":"Kim"} | reassign is not offered now. Nothing was sent.         |
      | reassign | /runs/1  | {"owner":""}    | reassign's fields don't fit its schema. Nothing was sent. |

  Scenario Outline: An act kept out of MCP keeps its form over HTTP, but look doesn't list it and act refuses it
    The comment handler is marked @NoMcp. A setting can keep an act out of MCP by its rel too.

    Given the workflow service on MVC, configured with:
      | linksforms.mcp.enabled      | true      |
      | linksforms.mcp.exclude.rels | <setting> |
    And a client asking for forms over HTTP is offered a "<act>" form on "/runs/1" to POST "<target>"
    When an agent acts "<act>" on "/runs/1" with '<fields>'
    Then the outcome is "rejected-before-sending", saying "<act> is not offered now. Nothing was sent."
    And the result doesn't offer "<act>"

    Examples:
      | setting  | act      | fields                     | target             |
      | discard  | comment  | {"text":"flaky","replies":[]} | /runs/1/comments   |
      | reassign | reassign | {"owner":"Kim"}            | /runs/1/assignment |

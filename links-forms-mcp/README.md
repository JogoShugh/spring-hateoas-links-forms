# links-forms-mcp

Your service already tells an HTTP client what it can do next, with links and forms. Why should an
agent on MCP get any less? Most MCP servers for an existing API hand the agent one tool per
operation, and the agent has to guess which ones make sense right now. This door hands it two.

- **`look`** reads a resource: its state, the acts it offers now, its links and what it embeds.
  With no resource, it starts at the service's entry point.
- **`act`** performs one of those acts, by the name `look` gave it, with the fields its schema asks
  for. The method and the target come from the form, never from the model.

Two tools, however many operations the service has. The acts an agent sees are the ones the
resource offers in the state it is in, the same ones a client asking for forms over HTTP sees.

## Getting Started

Your service needs [links-forms](../links-forms) and Spring AI's MCP server on Spring MVC:

```kotlin
dependencies {
    implementation("linksforms:links-forms-mcp:0.1.0")
    implementation("org.springframework.ai:spring-ai-starter-mcp-server-webmvc")
}
```

Then turn the door on:

```yaml
spring.ai.mcp.server.protocol: STREAMABLE
linksforms.mcp:
  enabled: true
  entry: /runs
```

## What an Agent Sees

`look` at a step that failed:

```json
{
  "resource": { "address": "http://localhost:8080/runs/1/steps/unit-tests", "state": { "name": "unit-tests", "status": "FAILED" } },
  "acts": [
    { "name": "restart", "method": "POST", "target": "http://localhost:8080/runs/1/steps/unit-tests/restart", "schema": { "type": "object" } }
  ],
  "links": [],
  "embedded": []
}
```

After `act`, the result is the same shape again, for the resource as it is now, with an `outcome`:
`acted`, `rejected-before-sending`, `invalid-input`, `not-authenticated`, `forbidden`,
`not-offered` or `failed`. The names and the shape are the same for every service, so one agent skill reads them all.

## Checked Before Sending

`act` looks first. An act the resource doesn't offer now is refused, and nothing is sent. Fields its
schema refuses are refused too, each problem said with where it is, and nothing is sent. The service
still checks what it gets, as always.

## As the Caller

The door holds nothing between calls and has no identity of its own. Each request it sends to the
service carries the `Authorization` and `Cookie` headers of the MCP request that called it, so your
service's security decides, exactly as it would for that caller over HTTP. An address on another
service is refused.

## Keeping an Act Out

- **`@NoMcp`** on a handler method, or a controller, keeps its acts out of MCP. Its form stays for
  HTTP clients, and its link stays.
- **`linksforms.mcp.exclude.rels`** and **`linksforms.mcp.exclude.operations`** do the same by
  setting.
- An act marked `@NoForm` has no form, so the door never offers it either.

This is not access control. Protect an act with Spring Security.

## Settings

| Property | What it does |
|---|---|
| `linksforms.mcp.enabled` | Opens the door. Off until set to `true`. |
| `linksforms.mcp.entry` | Where `look` starts with no resource. Defaults to `/`. |
| `linksforms.mcp.prefix` | A name in front of the tools, such as `workflow` for `workflow_look`, for an agent on several services. |
| `linksforms.mcp.exclude.rels` | Rels whose acts MCP may not perform. |
| `linksforms.mcp.exclude.operations` | Operations MCP may not perform, each a method and a path pattern, such as `POST /runs/{id}/restart`. |

## Not Yet

- Spring MVC only. WebFlux, and Spring AI 2 on Spring Boot 4, are next.
- A tool reads the caller from the servlet request, so the MCP server must run its tools on the
  request thread, as Spring AI's streamable and SSE transports on MVC do.

## Build and Test

```sh
./gradlew :links-forms-mcp:check
```

`src/test/resources/features/mcp.feature` runs a plain MCP client against links-forms' own workflow
service, with Spring AI's MCP server beside it. Read it as the specification.

## Credits

- [Model Context Protocol](https://modelcontextprotocol.io) and its Java SDK.
- [Spring AI](https://spring.io/projects/spring-ai), whose MCP server the door joins.

# spring-hateoas-links-forms

Forms beside the links a HAL service already returns, for a client that asks for them.

Have you ever looked at a HAL answer and wondered how a client is supposed to follow `restart`?
The link says where. It doesn't say how: which method, what content type, what goes in the body.
Most teams answer that in an OpenAPI document somewhere else, and the client reads both and hopes
they agree.

links-forms puts the answer right beside the link. Add one jar to a Spring service, and a client
that asks gets a `_forms` entry for each link that leads to an act: its method, its target, and the
JSON Schema of what to send. The forms follow upstream
[HAL Schema Forms](https://github.com/jbadeau/hal-schema-forms), by jbadeau. A client that doesn't
ask gets exactly what it got before.

## Before and After

Here is a step of a CI run that failed. This is the service's own answer, with links-forms on the
classpath and nobody asking:

```
$ curl -s http://localhost:8481/runs/1/steps/unit-tests
```

```json
{
  "name": "unit-tests",
  "status": "FAILED",
  "_links": {
    "self":    { "href": "http://localhost:8481/runs/1/steps/unit-tests" },
    "restart": { "href": "http://localhost:8481/runs/1/steps/unit-tests/restart" }
  }
}
```

Now the client asks, by naming the profile:

```
$ curl -s -H 'Accept-Profile: <https://github.com/jbadeau/hal-schema-forms>' \
    http://localhost:8481/runs/1/steps/unit-tests
```

```json
{
  "name": "unit-tests",
  "status": "FAILED",
  "_links": {
    "self":    { "href": "http://localhost:8481/runs/1/steps/unit-tests" },
    "restart": { "href": "http://localhost:8481/runs/1/steps/unit-tests/restart" },
    "profile": { "href": "https://github.com/jbadeau/hal-schema-forms" }
  },
  "_forms": {
    "restart": {
      "_links": { "target": { "href": "http://localhost:8481/runs/1/steps/unit-tests/restart" } },
      "method": "POST",
      "contentType": "application/json",
      "schema": { "type": "object", "additionalProperties": false }
    }
  }
}
```

Notice what didn't change. The service still decided that a failed step has `restart`. A running
step has `cancel` instead, and a finished one has neither, so their forms come and go with their
links. links-forms never adds an act. It only says how to perform the ones already offered.

The run itself has a `reassign` link whose handler reads a Lombok DTO with `@NotBlank owner` and
`@Size(max = 200) note`. Its form carries that, with no annotation written for the purpose:

```json
"reassign": {
  "_links": { "target": { "href": "http://localhost:8481/runs/1/assignment" } },
  "method": "POST",
  "contentType": "application/json",
  "schema": {
    "$schema": "https://json-schema.org/draft/2019-09/schema",
    "type": "object",
    "properties": {
      "note":  { "type": "string", "maxLength": 200 },
      "owner": { "type": "string", "minLength": 1 }
    },
    "required": ["owner"]
  }
}
```

These are real answers, captured from the sample workflow service the scenarios run against.

## Getting Started

Add the dependency. That's the whole install: no annotation, no controller change, no setting.

```kotlin
implementation("linksforms:links-forms:0.1.0")
```

```xml
<dependency>
  <groupId>linksforms</groupId>
  <artifactId>links-forms</artifactId>
  <version>0.1.0</version>
</dependency>
```

It isn't on Maven Central yet. Publish it to your local repository first:

```sh
./gradlew :links-forms:publishToMavenLocal
```

What it runs on:

- Spring Boot 3 or 4, Spring MVC or Spring WebFlux, Java 21 or later. It is built against 3.3.4.
  [`links-forms-boot4`](links-forms-boot4) puts this same jar in a Spring Boot 4 service and runs
  the same scenarios there.
- Spring HATEOAS is welcome but not required. Any HAL a handler writes works.

## Asking for Forms

A client asks by naming the profile, either of two ways:

```
curl -H 'Accept-Profile: <https://github.com/jbadeau/hal-schema-forms>' http://localhost:8080/runs/1
curl -H 'Accept: application/hal+json;profile="https://github.com/jbadeau/hal-schema-forms"' http://localhost:8080/runs/1
```

Every answer gets `Vary: Accept, Accept-Profile`, so caches keep the two answers apart. An answer
with forms names its profile three ways: the `profile` parameter of `Content-Type`, a
`Link: <...>; rel="profile"` header, and `_links.profile`.

## How It Works

links-forms is a Servlet filter on MVC and a `WebFilter` on WebFlux, set up by Boot
auto-configuration for whichever stack is running. When a client asks, it holds the answer, reads
the HAL, and writes `_forms` into each resource object: the top one and every one in `_embedded`.

For each link, it looks up the link's target in the service's own request mappings, the same ones
the `DispatcherServlet` or `DispatcherHandler` uses. Then:

- **A link gets a form** when its target, on this service, answers one unsafe method (POST, PUT,
  PATCH, DELETE) and no GET.
- **A link to read** (`self`, `log`), a templated link, and a link to another host get none.
- **A target that answers more than one act** is the service's to settle, by naming the method a
  rel means: `linksforms.methods.discard=DELETE`.
- **The schema** comes from the handler's `@RequestBody` type, out of any `Mono`, `Flux` or
  `HttpEntity`. It is JSON Schema 2019-09, generated by
  [victools jsonschema-generator](https://github.com/victools/jsonschema-generator) with Jackson's
  property names and Jakarta Validation's limits. Lombok classes and records work, since to the
  generator they are plain fields. An act with no body gets an empty object schema.

A form is a description, not a permission. The service still checks what it is sent. Send a blank
owner to `reassign` anyway and you get the service's own 400, same as always.

## Schemas from springdoc

If your service already publishes OpenAPI with springdoc, it has already said what each act takes,
with your descriptions and examples. So when springdoc is on the classpath, a form's schema is
springdoc's schema for that act's body, and a client is told what your Swagger UI tells a person.
Nothing to set: links-forms reads springdoc's document in process, the first time a client asks.

```json
"escalate": {
  "_links": { "target": { "href": "http://localhost:8481/runs/1/escalation" } },
  "method": "POST",
  "contentType": "application/json",
  "schema": {
    "$schema": "https://json-schema.org/draft/2019-09/schema",
    "title": "Escalate a run",
    "description": "Ask another team for help. Only an unfinished run can be escalated.",
    "type": "object",
    "required": ["reason"],
    "properties": {
      "reason": { "type": "string", "description": "Why the run needs help", "examples": ["unit-tests keeps failing"] },
      "note": { "type": ["string", "null"], "maxLength": 200 },
      "to": { "$ref": "#/$defs/Contact" },
      "cc": { "$ref": "#/$defs/Contact" }
    },
    "$defs": { "Contact": { "type": "object", "properties": { "name": { "type": "string" }, "team": { "type": "string" } } } }
  }
}
```

- **The operation's `summary`** becomes the schema's `title`, its `description` the schema's. An act
  with no body, like discarding a run, gets them too, on its empty object schema.
- **Each schema stands alone.** Every type the body reaches is copied into the schema's own `$defs`,
  and every pointer points there. A type that contains itself, like a comment whose replies are
  comments, works the same way.
- **One schema version.** springdoc 2 writes OpenAPI 3.0 and springdoc 3 writes 3.1. Either way the
  form's schema is JSON Schema 2019-09, as HAL Schema Forms asks: `nullable` becomes a `"null"` type,
  `example` becomes `examples`, and OpenAPI-only words are dropped.
- **An act springdoc doesn't list**, one marked `@Hidden` say, keeps the generated schema.
- **`linksforms.schemas=generated`** turns springdoc off, and every form gets the generated schema.

## HAL-FORMS Too

Some clients read [HAL-FORMS](https://rwcbook.github.io/hal-forms/) instead: Spring HATEOAS clients,
and some agents. A client asks for it by media type, and gets the same acts as `_templates`:

```
curl -H 'Accept: application/prs.hal-forms+json' http://localhost:8080/runs/1
```

- **Your handler still writes HAL.** links-forms asks the handler for `application/hal+json` and
  rewrites the answer, so a service that never turned HAL-FORMS on answers that client anyway.
- **The same acts:** the same rules, the same opt-outs, the same schemas. Each template is keyed by
  its rel, with flat properties from the schema: `required`, `minLength`, `maxLength`, `min`, `max`,
  `regex`, `options` from `enum`, a `prompt` from the field's title or description, and a `type`.
- **Templates go at the top of the answer,** where the HAL-FORMS spec puts them. A step's acts show
  up when a client reads the step. An answer with no act carries an empty `_templates`, since the
  spec requires it.
- **A body that nests gets no template.** Flat properties can't say a contact inside the body, and a
  template that left it out would send an incomplete body. The HAL Schema Forms form still has it.
- **An answer that already has `_templates`** is left exactly as your service wrote it.
- **A lone template** is keyed by its rel, so a client can tell which act it is. The HAL-FORMS spec
  says a lone one SHOULD be named `default`; `linksforms.hal-forms.lone-template=default` does that.
- **`linksforms.hal-forms.enabled=false`** turns it off.

## The MCP Door

There is one more door, in its own jar so links-forms doesn't pull in Spring AI:
[`links-forms-mcp`](links-forms-mcp). It gives an agent two MCP tools, `look` and `act`, that carry
the same links and forms. It's off until you turn it on.

## Media Types

Only an answer sent as `application/hal+json` gets forms by default, on every path. Plain
`application/json` doesn't say it is HAL, and a `_links` key there may mean something else
entirely. A service that sends HAL as another media type opts in, by setting or by annotation:

```yaml
linksforms:
  media-types:
    json:                                # Spring's MediaType.APPLICATION_JSON
      paths: /runs/**, /orders/{id}
      exclude-paths: /runs/*/log
    hal-json:                            # on by default; narrow it like any other
      exclude-paths: /admin/**
    "[application/vnd.acme.run+json]":   # any media type, written whole in brackets
      paths: /**
```

- **A key** is Spring's name for a media type, as `MediaType` declares it, in kebab case:
  `application-json`, or `json` for short; `problem-json`; `hal-json`. Any other type is written
  whole, in brackets. A name that means no media type stops the service at startup, so a typo like
  `jsno` can't quietly turn nothing on.
- **paths** are path patterns as a controller maps them. Every answer is `/**`, and even that is
  written out; nothing is assumed except for `hal-json`.
- **exclude-paths** wins over paths and over the annotation.
- **`@FormsFor(MediaType.APPLICATION_JSON_VALUE)`** on a handler method, or on a controller for all
  its handlers, opts its answers of that type in.

Stock WebFlux answers a client that names no media type with plain JSON. Such a client should send
`Accept: application/hal+json`.

This is how a service already doing HAL as `application/json` moves forward one controller at a
time: opt in one path or one `@FormsFor` handler, let a client use those forms, then widen.

## Keeping an Act Out

Mark a handler method, or a whole controller, with `@NoForm`. Its links stay, since they're the
service's to give, but no form goes beside them. Settings can keep acts out too (below). Exclusions
add up, and no setting brings back an act an annotation keeps out.

This is not access control. A client can still send the request. Protect an act with Spring
Security.

## Settings

None is needed.

| Property | What it does |
|---|---|
| `linksforms.methods.<rel>` | For a link whose target answers more than one act, the method its rel means, such as `linksforms.methods.discard=DELETE`. |
| `linksforms.exclude.rels` | Rels whose links get no form, such as `linksforms.exclude.rels=discard`. |
| `linksforms.exclude.operations` | Operations that get no form, each a method and a path pattern as the controller maps it, separated by commas, such as `POST /admin/**, DELETE /runs/{id}`. |
| `linksforms.media-types.<type>.paths` | Path patterns whose answers of that media type get forms, such as `linksforms.media-types.json.paths=/runs/**`. Only `hal-json` has any by default: `/**`. |
| `linksforms.media-types.<type>.exclude-paths` | Path patterns whose answers of that type never get forms, marked `@FormsFor` or not. |
| `linksforms.schemas` | Where forms' schemas come from: `springdoc` (the default, when springdoc is there) or `generated`. |
| `linksforms.hal-forms.enabled` | Whether a client asking for `application/prs.hal-forms+json` gets templates. On by default. |
| `linksforms.hal-forms.lone-template` | How a lone template is keyed: `rel` (the default) or `default`, as the HAL-FORMS spec suggests. |
| `linksforms.profile` | The profile forms follow, by which a client asks and an answer names. Defaults to upstream HAL Schema Forms. |

## Not Yet

- MVC async handlers (`DeferredResult`, `Callable`) and WebFlux functional endpoints
  (`RouterFunction`) get no forms.
- A rel with an array of links gets no forms.
- A link built from a public base URL that differs from the host the request arrived at is treated
  as another service's.
- Schemas are inline in every form; there is no shared schema by URL, no integrity hash, and no
  form title.
- The ETag a service sets is left as it is, so `If-Match` still matches the service's own value.
- An act that isn't offered says nothing about why.
- With springdoc groups, only the default document is read.

## Build and Test

```sh
./gradlew check
```

The features (`links-forms.feature`, `springdoc.feature` and `hal-forms.feature`, in
`links-forms/src/test/resources/features`) run against a workflow service
written as stock Spring, once on MVC and once on WebFlux, through a plain HTTP client. Read them
as the specification: each scenario is one thing a client can count on.

## Modules

| Module | What it is |
|---|---|
| [links-forms](links-forms) | The library: one jar, Spring MVC or WebFlux, Spring Boot 3 or 4, Java 21+. |
| [links-forms-boot4](links-forms-boot4) | The same jar and the same scenarios, run in a Spring Boot 4 service. |
| [links-forms-mcp](links-forms-mcp) | The MCP door: two tools, look and act, over the same links and forms. |

## Credits

- [Architectural Styles and the Design of Network-based Software Architectures](https://ics.uci.edu/~fielding/pubs/dissertation/top.htm)
  by Roy Fielding (2000), the dissertation that defines REST, hypermedia as the engine of
  application state among its constraints.
- [REST APIs must be hypertext-driven](https://roy.gbiv.com/untangled/2008/rest-apis-must-be-hypertext-driven)
  by Roy Fielding (2008): a client should need nothing but the entry point and the media types,
  and follow what each answer offers. Forms beside links are one way to give it that.
- [HAL Schema Forms](https://github.com/jbadeau/hal-schema-forms) by jbadeau, the format every
  form here follows.
- [HAL](https://datatracker.ietf.org/doc/html/draft-kelly-json-hal) by Mike Kelly.
- [victools jsonschema-generator](https://github.com/victools/jsonschema-generator), which turns a
  request body type into its schema.
- [springdoc-openapi](https://springdoc.org), whose document gives the schemas when a service has it.
- [HAL-FORMS](https://rwcbook.github.io/hal-forms/) by Mike Amundsen.

## License

[Apache License 2.0](LICENSE).

# links-forms on Spring Boot 4

Does a library built against Spring Boot 3 still work in a Spring Boot 4 service? This module
answers that by trying it. Nothing here ships.

It takes the [links-forms](../links-forms) jar as built, unchanged, and puts it in the same workflow
service links-forms' own features read, this time on Spring Boot 4.0.0 (Spring Framework 7, Spring
HATEOAS 3), once on MVC and once on WebFlux.

## What It Checks

The scenarios in `src/test/resources/features/spring-boot-4.feature`, each on both stacks:

- A client that doesn't ask gets the answer unchanged.
- Each step offers forms for the acts its state allows.
- Acts kept out by `@NoForm` or by setting get no form.
- A form's schema says what its act takes: `owner` required, `note` at most 200 characters.
- Plain JSON gets forms only where the service opts in, by `linksforms.media-types.json`,
  `application-json` or `[application/json]`.
- A media type links-forms doesn't know stops the service at startup.

It also reads springdoc 3.0.0's document in process, the springdoc line built on Boot 4, which
writes OpenAPI 3.1.0 by default.

## What Boot 4 Changed

Two things, both small:

- Spring 7's `HttpHeaders` is no longer a `Map`. links-forms reads headers with
  `getValuesAsList`, which both lines have.
- Spring Boot 4 moved the Netty server class, so this module carries its own copy of that one test
  class. Everything else is links-forms' own test sources, compiled here.

## Build and Test


```sh
./gradlew :links-forms-boot4:check
```

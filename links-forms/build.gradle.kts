plugins {
    `java-library`
    kotlin("jvm")
    kotlin("plugin.spring")
}

// links-forms: a form beside each link a HAL answer already carries, for a client that asks for one.
// A stock Spring service, MVC or WebFlux, adds the jar and nothing else. The forms follow upstream
// HAL Schema Forms (https://github.com/jbadeau/hal-schema-forms). 
group = "linksforms"

dependencies {
    api(platform("org.springframework.boot:spring-boot-dependencies:3.3.4"))
    api("com.fasterxml.jackson.core:jackson-databind")
    implementation("org.springframework:spring-web")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    // A form's schema, from the type its handler reads: Jackson's names, Jakarta Validation's limits.
    implementation(platform("com.github.victools:jsonschema-generator-bom:4.38.0"))
    implementation("com.github.victools:jsonschema-generator")
    implementation("com.github.victools:jsonschema-module-jackson")
    implementation("com.github.victools:jsonschema-module-jakarta-validation")
    implementation("jakarta.validation:jakarta.validation-api")
    // One of the two stacks is there at run time; each adapter is loaded only with its own.
    compileOnly("org.springframework:spring-webmvc")
    compileOnly("jakarta.servlet:jakarta.servlet-api")
    compileOnly("org.springframework:spring-webflux")
    compileOnly("io.projectreactor:reactor-core")
    // springdoc, when a service has it: forms' schemas come from its document. Read the same way on 2.x and 3.x.
    compileOnly("org.springdoc:springdoc-openapi-starter-common:2.6.0")

    // The workflow service the features read: stock Spring HATEOAS, on MVC and on WebFlux.
    testImplementation("org.springframework.boot:spring-boot-starter-hateoas")
    testImplementation("org.springframework.boot:spring-boot-starter-webflux")
    testImplementation("org.springframework.boot:spring-boot-starter-validation")
    testImplementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    // springdoc 2.6.0 is the line built on Spring Boot 3.3.
    testImplementation("org.springdoc:springdoc-openapi-starter-webmvc-api:2.6.0")
    testImplementation("org.springdoc:springdoc-openapi-starter-webflux-api:2.6.0")
    // The validator a client checks bodies with, so a form's schema is tested as a client reads it.
    testImplementation("io.github.optimumcode:json-schema-validator:0.5.4")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")
    testImplementation(platform("io.cucumber:cucumber-bom:7.18.0"))
    testImplementation("io.cucumber:cucumber-java")
    testImplementation("io.cucumber:cucumber-junit-platform-engine")
    testImplementation("org.junit.platform:junit-platform-suite")
    testImplementation("org.junit.jupiter:junit-jupiter-api")
}

kotlin {
    jvmToolchain(21)
    compilerOptions { javaParameters = true }
}

tasks.withType<Test> {
    useJUnitPlatform()
}

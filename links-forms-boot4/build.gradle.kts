plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
}

// links-forms-boot4: links-forms' jar, built against Spring Boot 3, in a service on Spring Boot 4.
// The workflow service and the steps are links-forms' own test sources; only the Netty server class,
// which Spring Boot 4 moved, is this module's.
dependencies {
    testImplementation(project(":links-forms"))
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:4.0.0"))
    testImplementation("org.springframework.boot:spring-boot-starter-hateoas")
    testImplementation("org.springframework.boot:spring-boot-starter-webflux")
    testImplementation("org.springframework.boot:spring-boot-starter-validation")
    testImplementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    // springdoc 3.0.0 is the line built on Spring Boot 4.0.0.
    testImplementation("org.springdoc:springdoc-openapi-starter-webmvc-api:3.0.0")
    testImplementation("org.springdoc:springdoc-openapi-starter-webflux-api:3.0.0")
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
    sourceSets["test"].kotlin {
        srcDir("../links-forms/src/test/kotlin")
        exclude { it.file.path.endsWith("/links-forms/src/test/kotlin/linksforms/workflow/webflux/NettyServer.kt") }
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
}

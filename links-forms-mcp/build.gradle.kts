plugins {
    `java-library`
    kotlin("jvm")
    kotlin("plugin.spring")
}

// links-forms-mcp: the MCP door. Two fixed tools, look and act, that carry the links and forms links-forms writes,
// for a service on Spring AI's MCP server. Its own jar, so links-forms doesn't pull in Spring AI. Off until
// linksforms.mcp.enabled=true.
group = "linksforms"

dependencies {
    api(project(":links-forms"))
    api(platform("org.springframework.boot:spring-boot-dependencies:3.5.15"))
    api(platform("org.springframework.ai:spring-ai-bom:1.1.8"))
    // The MCP SDK line Spring AI 1.1 is built on.
    compileOnly("io.modelcontextprotocol.sdk:mcp-core:0.18.3")
    compileOnly("org.springframework.boot:spring-boot-autoconfigure")
    compileOnly("org.springframework:spring-webmvc")
    compileOnly("jakarta.servlet:jakarta.servlet-api")
    // Fields checked before sending, with the validator the tests use.
    implementation("io.github.optimumcode:json-schema-validator:0.5.4")

    // The workflow service links-forms' own features read, here with Spring AI's MCP server beside it.
    testImplementation("org.springframework.ai:spring-ai-starter-mcp-server-webmvc")
    testImplementation("io.modelcontextprotocol.sdk:mcp:0.18.3")
    testImplementation("org.springframework.boot:spring-boot-starter-hateoas")
    testImplementation("org.springframework.boot:spring-boot-starter-webflux")
    testImplementation("org.springframework.boot:spring-boot-starter-validation")
    testImplementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    testImplementation("org.springdoc:springdoc-openapi-starter-webmvc-api:2.8.17")
    testImplementation("org.springdoc:springdoc-openapi-starter-webflux-api:2.8.17")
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
    sourceSets["test"].kotlin { srcDir("../links-forms/src/test/kotlin") }
}

tasks.withType<Test> {
    useJUnitPlatform()
}

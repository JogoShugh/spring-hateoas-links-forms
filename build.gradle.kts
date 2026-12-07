plugins {
    kotlin("jvm") version "2.3.0" apply false
    kotlin("plugin.spring") version "2.3.0" apply false
}

subprojects {
    group = "linksforms"
    version = "0.1.0"

    repositories {
        mavenCentral()
    }

    // Each module publishes as linksforms:<module>: ./gradlew publishToMavenLocal.
    apply(plugin = "maven-publish")
    plugins.withId("java") {
        configure<JavaPluginExtension> { withSourcesJar() }
        configure<PublishingExtension> {
            publications { create<MavenPublication>("maven") { from(components["java"]) } }
        }
    }
}

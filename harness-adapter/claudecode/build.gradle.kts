dependencies {
    implementation(libs.spring.boot.starter)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.slf4j.api)
    implementation(libs.jackson.databind)
    implementation(libs.mapstruct)
    // UUIDv7 ids of new Claude Code sessions.
    implementation(libs.java.uuid.generator)
    annotationProcessor(libs.mapstruct.processor)

    testImplementation(testFixtures(project(":harness-application")))
    testImplementation(libs.spring.boot.starter.test)
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Amapstruct.defaultComponentModel=spring")
}

tasks.jacocoTestCoverageVerification {
    violationRules {
        rule {
            limit {
                minimum = "0.50".toBigDecimal()
            }
        }
    }
}

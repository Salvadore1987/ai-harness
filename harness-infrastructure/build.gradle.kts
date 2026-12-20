plugins {
    `java-library`
    `java-test-fixtures`
}

dependencies {
    api(project(":harness-application"))

    implementation(libs.spring.boot.starter)
    implementation(libs.spring.boot.starter.validation)
    // RestClient of the http_fetch tool.
    implementation(libs.spring.boot.starter.restclient)
    implementation(libs.spring.ai.starter.mcp.client)
    // MCP server of the harness tools for Claude Code (ADR-013).
    implementation(libs.mcp.core)
    implementation(libs.mcp.json.jackson3)
    implementation(libs.picocli)
    implementation(libs.jline)
    implementation(libs.mapstruct)
    // UUIDv7 ids of the desktop turns.
    implementation(libs.java.uuid.generator)
    // Frontmatter of the SKILL.md files.
    implementation(libs.jackson.dataformat.yaml)
    annotationProcessor(libs.mapstruct.processor)
    annotationProcessor(libs.spring.boot.configuration.processor)
    // Reachability metadata of the picocli commands for the native image.
    annotationProcessor(libs.picocli.codegen)

    testFixturesImplementation(platform(libs.spring.ai.bom))
    testFixturesImplementation(platform(libs.spring.boot.bom))
    testFixturesImplementation(libs.spring.ai.starter.mcp.client)

    testImplementation(testFixtures(project(":harness-application")))
    // AgentLiveIT drives the built-in tools with a real Ollama model.
    testImplementation(project(":harness-adapter:ollama"))
    testImplementation(testFixtures(project(":harness-adapter:ollama")))
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.wiremock.standalone)
    // Log4j2 as in the application, so that tests can check what reaches the logs.
    testImplementation(libs.spring.boot.starter.log4j2)
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Amapstruct.defaultComponentModel=spring")
    options.compilerArgs.add("-Aproject=${project.group}/${project.name}")
}

// The recipes of the docs are also the README of an exported knowledge collection.
tasks.processResources {
    from(rootProject.file("docs/knowledge-export.md")) {
        into("knowledge")
    }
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

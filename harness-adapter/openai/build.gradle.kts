dependencies {
    implementation(libs.spring.boot.starter)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.openai.java)
    implementation(libs.slf4j.api)
    implementation(libs.jackson.databind)
    implementation(libs.mapstruct)
    annotationProcessor(libs.mapstruct.processor)
    annotationProcessor(libs.spring.boot.configuration.processor)

    testImplementation(testFixtures(project(":harness-application")))
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.wiremock.standalone)
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Amapstruct.defaultComponentModel=spring")
    options.compilerArgs.add("-Aproject=${project.group}/${project.name}")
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

// Collects the reflection the OpenAI SDK needs in the native image from the WireMock tests:
// ./gradlew :harness-adapter:openai:test -PnativeAgent writes build/native-agent; its reflection
// entries of com.openai, kotlin, kotlinx and com.fasterxml.jackson and its kotlin resources go to
// src/main/resources/META-INF/native-image/.../reachability-metadata.json (ADR-011, section 4).
if (providers.gradleProperty("nativeAgent").isPresent) {
    tasks.test {
        javaLauncher.set(javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(libs.versions.jdk.get()))
            nativeImageCapable.set(true)
        })
        val output = layout.buildDirectory.dir("native-agent").get().asFile
        jvmArgs("-agentlib:native-image-agent=config-output-dir=$output")
        outputs.upToDateWhen { false }
    }
}

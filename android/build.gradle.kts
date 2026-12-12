// Force patched transitive versions on the buildscript/plugin classpath. These libraries are
// used by Android build tooling, not shipped in the APK, but GitHub Dependabot still reports them
// against this manifest. Versions are checked by scripts/audit-dependencies.mjs.
buildscript {
    configurations.classpath {
        resolutionStrategy {
            force(
                "io.netty:netty-common:4.1.137.Final",
                "io.netty:netty-buffer:4.1.137.Final",
                "io.netty:netty-resolver:4.1.137.Final",
                "io.netty:netty-transport:4.1.137.Final",
                "io.netty:netty-codec:4.1.137.Final",
                "io.netty:netty-handler:4.1.137.Final",
                "io.netty:netty-codec-http:4.1.137.Final",
                "io.netty:netty-codec-http2:4.1.137.Final",
                "io.netty:netty-handler-proxy:4.1.137.Final",
                "org.bouncycastle:bcpkix-jdk18on:1.85",
                "org.bouncycastle:bcprov-jdk18on:1.85",
                "com.google.guava:guava:33.7.2-jre",
                "org.jdom:jdom2:2.0.6.1",
                "org.bitbucket.b_c:jose4j:0.9.6",
                "org.apache.commons:commons-compress:1.26.0",
                "org.apache.commons:commons-lang3:3.18.0",
                "commons-io:commons-io:2.16.1",
                "com.google.protobuf:protobuf-java:3.25.5",
                "com.google.protobuf:protobuf-kotlin:3.25.5",
                "com.google.protobuf:protobuf-java-util:3.25.5",
            )
        }
    }
}

plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.jvm") version "2.4.21" apply false
}

tasks.register("verifyForcedDependencies") {
    description = "Fails when the buildscript classpath resolves a known-vulnerable version."
    doLast {
        val expected = mapOf(
            "io.netty:netty-common" to "4.1.137.Final",
            "io.netty:netty-buffer" to "4.1.137.Final",
            "io.netty:netty-resolver" to "4.1.137.Final",
            "io.netty:netty-transport" to "4.1.137.Final",
            "io.netty:netty-codec" to "4.1.137.Final",
            "io.netty:netty-handler" to "4.1.137.Final",
            "io.netty:netty-codec-http" to "4.1.137.Final",
            "io.netty:netty-codec-http2" to "4.1.137.Final",
            "io.netty:netty-handler-proxy" to "4.1.137.Final",
            "com.google.guava:guava" to "33.7.2-jre",
            "org.apache.commons:commons-lang3" to "3.18.0",
            "com.google.protobuf:protobuf-java" to "3.25.5",
            "com.google.protobuf:protobuf-kotlin" to "3.25.5",
            "com.google.protobuf:protobuf-java-util" to "3.25.5",
        )
        val problems = mutableListOf<String>()
        buildscript.configurations.getByName("classpath").resolvedConfiguration.resolvedArtifacts.forEach { artifact ->
            val id = artifact.moduleVersion.id
            val coordinate = "${id.group}:${id.name}"
            val required = expected[coordinate]
            if (required != null && id.version != required) {
                problems.add("$coordinate resolved to ${id.version}, expected $required")
            }
        }
        if (problems.isNotEmpty()) {
            throw GradleException("Vulnerable buildscript dependencies: ${problems.joinToString("; ")}")
        }
        println("Forced buildscript dependencies verified.")
    }
}

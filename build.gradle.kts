import java.util.zip.ZipFile

plugins {
    java
    id("com.diffplug.spotless") version "7.0.2"
    id("org.springframework.boot") version "4.1.2"
    id("io.spring.dependency-management") version "1.1.7"
}
group = "org.example"
version = "0.0.1-SNAPSHOT"
java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }
repositories { mavenCentral() }

val mockitoAgent = configurations.create("mockitoAgent") { isCanBeConsumed = false }

dependencies {
    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")

    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-opentelemetry")
    implementation("org.springframework.boot:spring-boot-starter-kafka")
    implementation("io.micrometer:micrometer-registry-prometheus")
    implementation("io.github.resilience4j:resilience4j-spring-boot4:2.4.0")
    implementation("org.springframework.boot:spring-boot-starter-aspectj")
    implementation("net.javacrumbs.shedlock:shedlock-spring:7.11.0")
    runtimeOnly("org.postgresql:postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    mockitoAgent("org.mockito:mockito-core") { isTransitive = false }
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test>().configureEach {
    jvmArgumentProviders.add(
        CommandLineArgumentProvider { listOf("-javaagent:${mockitoAgent.singleFile}") }
    )
}

tasks.test { useJUnitPlatform { excludeTags("integration") } }
tasks.register<Test>("integrationTest") {
    group = "verification"
    // A previous result says nothing about the database and broker running now.
    outputs.upToDateWhen { false }
    description = "Real PostgreSQL + Kafka tests; start compose dependencies first"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("integration") }
    shouldRunAfter(tasks.test)
}

spotless {
    java {
        googleJavaFormat("1.28.0").aosp()
        removeUnusedImports()
    }
}

// One offline artifact also served by Spring Boot at /.
tasks.processResources {
    from("docs") {
        include("patterns.html")
        rename("patterns.html", "index.html")
        into("static")
    }
}

val verifyPatternsPackaging = tasks.register("verifyPatternsPackaging") {
    group = "verification"
    description = "Verify that the executable jar contains the current patterns table"
    dependsOn(tasks.bootJar)
    inputs.file("docs/patterns.html")
    inputs.file(tasks.bootJar.flatMap { it.archiveFile })
    doLast {
        val jarFile = tasks.bootJar.get().archiveFile.get().asFile
        ZipFile(jarFile).use { archive ->
            val entry = archive.getEntry("BOOT-INF/classes/static/index.html")
                ?: error("Patterns table is missing from the executable jar")
            val packaged = archive.getInputStream(entry).use { it.readBytes() }
            check(packaged.contentEquals(file("docs/patterns.html").readBytes())) {
                "Packaged table differs from docs/patterns.html"
            }
        }
    }
}
tasks.check { dependsOn(verifyPatternsPackaging) }

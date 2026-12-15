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
dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-opentelemetry")
    implementation("org.springframework.boot:spring-boot-starter-kafka")
    implementation("io.micrometer:micrometer-registry-prometheus")
    implementation("io.github.resilience4j:resilience4j-spring-boot4:2.4.0")
    implementation("org.springframework.boot:spring-boot-starter-aspectj")
    implementation("net.javacrumbs.shedlock:shedlock-spring:7.11.0")
    implementation("net.javacrumbs.shedlock:shedlock-provider-jdbc-template:7.11.0")
    runtimeOnly("org.postgresql:postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
tasks.test { useJUnitPlatform { excludeTags("integration") } }
tasks.register<Test>("integrationTest") {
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
        include("index.html")
        into("static")
    }
}

// Fail packaging if the offline talk is missing or differs from the canonical source.
val verifyTalkPackaging = tasks.register("verifyTalkPackaging") {
    group = "verification"
    description = "Verify that the executable jar contains the current HTML talk"
    dependsOn(tasks.bootJar)
    inputs.file("docs/index.html")
    inputs.file(tasks.bootJar.flatMap { it.archiveFile })
    doLast {
        val jarFile = tasks.bootJar.get().archiveFile.get().asFile
        ZipFile(jarFile).use { archive ->
            val entry = archive.getEntry("BOOT-INF/classes/static/index.html")
                ?: error("HTML talk is missing from the executable jar")
            val packaged = archive.getInputStream(entry).use { it.readBytes() }
            check(packaged.contentEquals(file("docs/index.html").readBytes())) {
                "Packaged HTML talk differs from docs/index.html"
            }
        }
    }
}
tasks.check { dependsOn(verifyTalkPackaging) }

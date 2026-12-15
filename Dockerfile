FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY gradle gradle
COPY gradlew settings.gradle.kts build.gradle.kts ./
RUN chmod +x gradlew
COPY src src
COPY docs docs
RUN ./gradlew --no-daemon spotlessCheck test bootJar verifyTalkPackaging

FROM eclipse-temurin:25-jdk AS tests
WORKDIR /workspace
COPY --from=build /workspace /workspace
COPY --from=build /root/.gradle /root/.gradle
ENTRYPOINT ["./gradlew", "--no-daemon", "integrationTest"]

FROM eclipse-temurin:25-jre AS runtime
WORKDIR /app
COPY --from=build /workspace/build/libs/demo-patterns-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "app.jar"]

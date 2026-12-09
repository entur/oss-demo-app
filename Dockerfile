FROM eclipse-temurin:25-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
COPY src src
RUN ./gradlew --no-daemon installDist

FROM gcr.io/distroless/java25-debian13:nonroot
COPY --from=build /app/build/install/oss-demo-app/lib /app/lib
EXPOSE 8080
ENTRYPOINT ["/usr/bin/java", "-cp", "/app/lib/*", "demo.MainKt"]

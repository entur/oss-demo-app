FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
COPY src src
RUN ./gradlew --no-daemon installDist

FROM eclipse-temurin:21-jre
COPY --from=build /app/build/install/oss-demo-app /opt/app
USER 10001
EXPOSE 8080
ENTRYPOINT ["/opt/app/bin/oss-demo-app"]

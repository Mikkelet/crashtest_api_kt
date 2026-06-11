FROM gradle:8.11-jdk21-alpine AS build
WORKDIR /src
COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY src ./src
RUN gradle --no-daemon installDist

FROM eclipse-temurin:21-jre-alpine
COPY --from=build /src/build/install/crashtest_api_kt /app
EXPOSE 8080
ENV JAVA_OPTS=""
ENTRYPOINT ["/app/bin/crashtest_api_kt"]

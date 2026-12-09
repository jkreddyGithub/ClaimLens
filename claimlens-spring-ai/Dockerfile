# ClaimLens — Spring AI edition container.
# NOTE: this Dockerfile is provided for completeness; `docker build` was
# NOT run for this edition (no Docker CLI exists in the build sandbox).
# Its steps mirror the verified local build exactly.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY . .
# Full build with tests skipped inside the image build; the eval gate is
# expected to have run green in CI / locally before packaging (mvn test).
RUN mvn -q -DskipTests package -pl claimlens-app -am

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/claimlens-app/target/claimlens-app-1.0.0.jar app.jar
EXPOSE 8080
# Default wiring: stub ChatModel (fully offline), in-process tools via the
# Spring AI @Tool beans, AgentCore adapter inert until
# CLAIMLENS_AGENTCORE_ARN is set.
ENTRYPOINT ["java", "-jar", "app.jar"]

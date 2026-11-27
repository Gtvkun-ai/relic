FROM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /app
COPY pom.xml ./
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B package -DskipTests
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S relic && adduser -S relic -G relic
COPY --from=build /app/target/relic-worker-*.jar /app/app.jar
USER relic
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

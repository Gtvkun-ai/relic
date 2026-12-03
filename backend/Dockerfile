# syntax=docker/dockerfile:1

FROM maven:3.9-eclipse-temurin-26-alpine AS build
WORKDIR /app

# Tách bước tải dependency để tận dụng cache khi chỉ sửa code Java.
COPY pom.xml ./
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B package -DskipTests

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

# JasperReports cần AWT/fontconfig ngay cả khi xuất PDF headless trên Alpine.
RUN apk add --no-cache fontconfig freetype font-dejavu \
    && addgroup -S relic && adduser -S relic -G relic
COPY --from=build /app/target/relic-backend-*.jar /app/app.jar
RUN mkdir -p /app/uploads && chown -R relic:relic /app

USER relic
EXPOSE 8080

HEALTHCHECK --interval=10s --timeout=3s --start-period=30s --retries=6 \
    CMD wget -qO- http://127.0.0.1:8080/api/v1/health || exit 1

ENTRYPOINT ["java", "-Djava.awt.headless=true", "-jar", "/app/app.jar"]

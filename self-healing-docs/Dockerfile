# syntax=docker/dockerfile:1

FROM eclipse-temurin:25-jdk-alpine AS builder
WORKDIR /build

COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY self-healing-docs/pom.xml self-healing-docs/license-header self-healing-docs/
COPY self-healing-docs/src self-healing-docs/src

RUN chmod +x mvnw && ./mvnw -B -pl self-healing-docs package -DskipTests \
    && cp self-healing-docs/target/self-healing-docs-*.jar /build/app.jar \
    && rm -f /build/self-healing-docs/target/*.original

FROM eclipse-temurin:25-jre-alpine
COPY --from=builder /build/app.jar /opt/action/app.jar

ENTRYPOINT ["java", "-Dspring.profiles.active=action", "-jar", "/opt/action/app.jar"]

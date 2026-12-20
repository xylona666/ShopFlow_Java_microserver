# Builds one service: docker build --build-arg SERVICE=order-service .
FROM maven:3.9-eclipse-temurin-21 AS build
ARG SERVICE
WORKDIR /src
COPY pom.xml .
COPY contracts contracts
COPY inventory-service inventory-service
COPY order-service order-service
COPY notification-service notification-service
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -pl ${SERVICE} -am package -DskipTests

FROM eclipse-temurin:21-jre
ARG SERVICE
RUN useradd --system app
COPY --from=build /src/${SERVICE}/target/${SERVICE}-1.0.0.jar /app/app.jar
USER app
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]

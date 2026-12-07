# Etapa 1: compilación con Maven Wrapper y Java 21
FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /workspace

COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN sed -i 's/\r$//' mvnw .mvn/wrapper/maven-wrapper.properties \
    && chmod +x mvnw \
    && ./mvnw -B -DskipTests dependency:go-offline

COPY src src
RUN ./mvnw -B -DskipTests package

# Etapa 2: imagen ligera de ejecución
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

RUN mkdir -p /app/uploads

COPY --from=build /workspace/target/*.jar app.jar

ENV UPLOADS_DIR=/app/uploads

EXPOSE 8080

ENTRYPOINT ["java", "-Djava.awt.headless=true", "-jar", "/app/app.jar"]

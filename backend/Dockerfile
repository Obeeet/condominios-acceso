# Etapa 1: compilación con Maven Wrapper y Java 21
FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /workspace

COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -DskipTests dependency:go-offline

COPY src src
RUN ./mvnw -B -DskipTests package

# Etapa 2: imagen ligera de ejecución
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

RUN mkdir -p /app/uploads

COPY --from=build /workspace/target/*.jar app.jar

ENV SERVER_PORT=8080
ENV UPLOADS_DIR=/app/uploads

EXPOSE 8080
VOLUME ["/app/uploads"]

ENTRYPOINT ["java", "-jar", "/app/app.jar"]

FROM maven:3.10.0-eclipse-temurin-27 AS build

WORKDIR /workspace
COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests package

# A JDK, not a JRE: the service runs javac (javax.tools) to find syntax errors
FROM eclipse-temurin:21-jdk

WORKDIR /app
COPY --from=build /workspace/target/*.jar app.jar
RUN useradd --system --create-home appuser \
    && mkdir -p /app/.rag-cache \
    && chown -R appuser:appuser /app

USER appuser

EXPOSE 8082
ENTRYPOINT ["java", "-jar", "app.jar"]

# Sehatii backend image for the demo profile (S7-02 A). Build the jar first: .\mvnw.cmd -B package -DskipTests
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/sehatii-backend-0.1.0-SNAPSHOT.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

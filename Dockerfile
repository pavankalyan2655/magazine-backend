FROM gradle:9.8.2-jdk27 AS b
WORKDIR /a
COPY build.gradle settings.gradle ./
COPY gradle gradle
COPY gradlew ./
COPY gradlew.bat ./
COPY src src
RUN chmod +x gradlew && ./gradlew bootJar --no-daemon
FROM eclipse-temurin:27-jre
WORKDIR /app
COPY --from=b /a/build/libs/*.jar app.jar
ENTRYPOINT ["java","-jar","app.jar"]

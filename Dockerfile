FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew build.gradle settings.gradle ./
COPY gradle/ gradle/
COPY src/ src/
RUN ./gradlew --no-daemon bootJar && cp build/libs/*-SNAPSHOT.jar /orderflow.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /orderflow.jar .
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/orderflow.jar"]

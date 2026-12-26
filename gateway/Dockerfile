FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew ./
COPY gradle/ gradle/
COPY gateway/ gateway/
RUN ./gradlew --no-daemon -p gateway bootJar && cp gateway/build/libs/*-SNAPSHOT.jar /gateway.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /gateway.jar .
USER 10001:10001
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/gateway.jar"]

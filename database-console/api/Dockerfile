FROM maven:3.9.9-amazoncorretto-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -DskipTests dependency:go-offline
COPY src src
RUN mvn -q -DskipTests package

FROM amazoncorretto:21
WORKDIR /app
COPY --from=build /app/target/cosmic-database-console-api-*.jar app.jar
# Inside a container loopback is not reachable from outside it. Publish the port on this computer only:
# docker run -p 127.0.0.1:8081:8081
ENV DATABASE_CONSOLE_BIND_ADDRESS=0.0.0.0
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]

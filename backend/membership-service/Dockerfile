FROM maven:3.9.6-eclipse-temurin-21 AS builder
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -DskipTests package
RUN find target -maxdepth 1 -name "*.jar" ! -name "original-*.jar" -exec cp {} app.jar \;

FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app
COPY --from=builder /app/app.jar app.jar
EXPOSE 8083
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM maven:3.9.6-eclipse-temurin-21 AS dev
WORKDIR /app
COPY pom.xml .
COPY src ./src
CMD ["mvn", "spring-boot:run"]

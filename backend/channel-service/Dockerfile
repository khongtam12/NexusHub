FROM maven:3.9.6-eclipse-temurin-17 AS builder
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -B || true
COPY src ./src
RUN mvn package -DskipTests
RUN find target -maxdepth 1 -name "*.jar" ! -name "original-*.jar" -exec cp {} app.jar \;

FROM eclipse-temurin:17-jre AS runtime
WORKDIR /app
COPY --from=builder /app/app.jar app.jar
EXPOSE 8084
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM maven:3.9.6-eclipse-temurin-17 AS dev
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -B || true
COPY src ./src
CMD ["mvn", "spring-boot:run"]

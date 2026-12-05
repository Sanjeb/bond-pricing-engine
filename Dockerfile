# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
COPY tests ./tests
RUN mvn -q -B -o package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/target/bond-pricing-engine-1.0.0.jar /app/app.jar
COPY data ./data
EXPOSE 8080
ENTRYPOINT []
CMD ["sh", "-c", "java -jar /app/app.jar batch /app/data/sample/bonds.json > /app/results.json; s=$?; cat /app/results.json; echo; java -jar /app/app.jar bench 20000; exit $s"]

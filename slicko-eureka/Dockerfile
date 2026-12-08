# Build context = REPO ROOT (needs the parent POM).
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /w
COPY . .
RUN mvn -q -B -pl slicko-eureka -am -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd -r -u 1001 app
USER app
WORKDIR /app
COPY --from=build /w/slicko-eureka/target/*.jar app.jar
EXPOSE 8761
ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-jar","app.jar"]
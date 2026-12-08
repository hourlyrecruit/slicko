# Build context = REPO ROOT (needs the parent POM and slicko-common).
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /w
COPY . .
RUN mvn -q -B -pl slicko-commission -am -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd -r -u 1001 app
USER app
WORKDIR /app
COPY --from=build /w/slicko-commission/target/*.jar app.jar
EXPOSE 8089
# Health is checked by compose depends_on / the platform target group (no curl in the JRE image).
ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-jar","app.jar"]

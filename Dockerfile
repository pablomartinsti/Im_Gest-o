FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline
COPY src src
RUN ./mvnw -B -DskipTests package
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN groupadd --system im && useradd --system --gid im im
COPY --from=build /app/target/im-gestao-*.jar /app/app.jar
USER im
EXPOSE 8083
ENTRYPOINT ["java","-jar","/app/app.jar"]

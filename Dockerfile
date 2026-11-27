# Etapa 1: Build (compila .proto y empaqueta el JAR)
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app

COPY pom.xml .
RUN mvn dependency:go-offline -B

COPY src ./src
RUN mvn clean package -DskipTests -B

# Etapa 2: Runtime (imagen liviana solo con JRE 17)
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

# Puertos: 8081 (REST) y 9090 (gRPC)
EXPOSE 8081 9090

ENTRYPOINT ["java", "-jar", "app.jar"]
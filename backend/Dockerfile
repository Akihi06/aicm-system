FROM maven:3.9.16-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml ./
RUN mvn --batch-mode dependency:go-offline
COPY src ./src
RUN mvn --batch-mode package -DskipTests

FROM eclipse-temurin:17-jre
RUN useradd --system --uid 10001 --create-home aicm
WORKDIR /opt/aicm/app
COPY --from=build /workspace/target/aicm-server-*.jar aicm-server.jar
RUN mkdir -p logs tmp && chown -R aicm:aicm /opt/aicm
USER aicm
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "aicm-server.jar"]


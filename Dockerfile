FROM node:24-bookworm-slim AS ui
WORKDIR /app
RUN npm install -g pnpm@11.25.0
COPY frontend/package.json frontend/pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile
COPY frontend/ ./
RUN VITE_AICM_CLOUD=true pnpm build

FROM maven:3.9.16-eclipse-temurin-17 AS build
WORKDIR /app
COPY backend/pom.xml ./
COPY backend/src/main/ ./src/main/
COPY --from=ui /app/dist/ ./src/main/resources/static/
RUN mvn -B -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/aicm-server-*.jar /app/aicm.jar
ENV SPRING_PROFILES_ACTIVE=cloud JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=48 -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Xss512k"
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/aicm.jar"]

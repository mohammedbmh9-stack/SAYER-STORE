FROM gradle:8.13-jdk17 AS build
WORKDIR /workspace
COPY . .
RUN gradle --no-daemon :server:installDist
FROM eclipse-temurin:17-jre
WORKDIR /opt/sayer
COPY --from=build /workspace/server/build/install/server/ ./
EXPOSE 8080
ENTRYPOINT ["./bin/server"]

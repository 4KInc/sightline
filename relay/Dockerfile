# Runs the relay built by `./gradlew :relay:installDist` (see relay/deploy.sh).
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY relay/ /app/
ENV HOST=0.0.0.0
CMD ["/app/bin/relay"]

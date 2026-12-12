# Build: ../gradlew -p . installDist && docker build -t brumi-server .
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY build/install/brumi-server /app
# A fixed id, so files the server writes on the host (live traffic, data) can be given to it.
RUN useradd --system --uid 10001 brumi
USER brumi
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["/app/bin/brumi-server"]

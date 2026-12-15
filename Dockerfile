FROM eclipse-temurin:17-jdk-alpine

WORKDIR /app
COPY src/ src/
COPY web/ web/
COPY README.md README.md
RUN mkdir -p out && javac -d out src/*.java

ENV PORT=8080
EXPOSE 8080
# Let Java use 75% of the container's memory (its default is only 25%), so the full player
# list, every week of stats, and ESPN's stats all fit on a small server.
CMD ["java", "-XX:MaxRAMPercentage=75", "-cp", "out", "Main"]

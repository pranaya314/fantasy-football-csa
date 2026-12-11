FROM eclipse-temurin:17-jdk-alpine

WORKDIR /app
COPY src/ src/
COPY web/ web/
COPY README.md README.md
RUN mkdir -p out && javac -d out src/*.java

ENV PORT=8080
EXPOSE 8080
CMD ["java", "-cp", "out", "Main"]

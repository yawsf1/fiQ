# syntax=docker/dockerfile:1.7
# One build produces every service. Third-party jars form a single shared layer, so seven images cost about as much as one.
FROM maven:3.9-eclipse-temurin-25-alpine AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2/repository mvn -q -B -T1C -Pdist package -DskipUnit=true \
 && mkdir -p target/dist/app target/dist/lib && for s in common gateway identity account submission intelligence trust protection; do cp $s/target/$s-1.0.0.jar target/dist/app/$s.jar; cp -u $s/target/lib/* target/dist/lib/; done

FROM eclipse-temurin:25-jre-alpine AS base
RUN apk upgrade --no-cache && addgroup -S fiq && adduser -S -G fiq fiq
WORKDIR /app
COPY --from=build /src/target/dist/lib lib
COPY infra/run.sh /app/run.sh
USER fiq
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=4s --start-period=150s --retries=6 CMD wget -qO- http://127.0.0.1:8080/actuator/health/readiness >/dev/null || exit 1
ENTRYPOINT ["sh", "/app/run.sh"]

# Text recognition for screenshots lives only in the image that needs it.
FROM base AS submission-base
USER root
RUN apk add --no-cache tesseract-ocr tesseract-ocr-data-ara tesseract-ocr-data-fra tesseract-ocr-data-eng fontconfig
USER fiq

FROM base AS service
ARG SERVICE
ENV SERVICE=$SERVICE
COPY --from=build /src/target/dist/app/common.jar /src/target/dist/app/$SERVICE.jar app/
COPY --from=build /src/target/dist/cp/$SERVICE.cp app/classpath

FROM submission-base AS submission
ENV SERVICE=submission
COPY --from=build /src/target/dist/app/common.jar /src/target/dist/app/submission.jar app/
COPY --from=build /src/target/dist/cp/submission.cp app/classpath

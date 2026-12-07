# syntax=docker/dockerfile:1
# The context is microservices/; preserve the relative jar paths used by Gradle.
FROM eclipse-temurin:17-jdk-jammy AS framework
WORKDIR /workspace
COPY microhooks ./microhooks
RUN sed -i 's/\r$//' microhooks/gradlew && chmod +x microhooks/gradlew
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    cd microhooks && for part in core builder containers/spring brokers/kafka; do \
      ./gradlew --no-daemon -p "$part" jar || exit 1; \
    done

FROM framework AS builder
ARG SERVICE
COPY security ./security
COPY ${SERVICE} ./${SERVICE}
WORKDIR /workspace/${SERVICE}
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew
# Byte Buddy emits the runtime lookup tables outside the boot jar, in this directory.
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    ./gradlew --no-daemon clean test bootJar && \
    test -d .microhooks && mkdir /artifact && \
    find build/libs -maxdepth 1 -name '*.jar' ! -name '*-plain.jar' -exec cp {} /artifact/app.jar \; && \
    cp -r .microhooks /artifact/.microhooks && \
    cp src/main/resources/application.properties /artifact/application.properties

FROM eclipse-temurin:17-jre-jammy AS runtime
RUN apt-get update && apt-get install -y --no-install-recommends curl && \
    rm -rf /var/lib/apt/lists/* && \
    groupadd --gid 10001 app && useradd --uid 10001 --gid app --create-home app
WORKDIR /app
COPY --from=builder --chown=app:app /artifact/app.jar ./app.jar
COPY --from=builder --chown=app:app /artifact/.microhooks ./.microhooks
COPY --from=builder --chown=app:app /artifact/application.properties ./src/main/resources/application.properties
COPY docker/entrypoint.sh /usr/local/bin/healthlink-entrypoint
RUN sed -i 's/\r$//' /usr/local/bin/healthlink-entrypoint && chmod +x /usr/local/bin/healthlink-entrypoint
USER app
ENTRYPOINT ["healthlink-entrypoint"]

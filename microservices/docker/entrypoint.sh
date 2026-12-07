#!/bin/sh
set -eu
: "${MICROHOOKS_SERVICE_NAME:?Set the Microhooks service identity}"
: "${MICROHOOKS_BROKER_CLUSTER:=kafka:29092}"
# Microhooks reads a literal file instead of Spring's environment or the jar resources.
sed '/^microhooks\./d' src/main/resources/application.properties > /tmp/healthlink.properties
cat /tmp/healthlink.properties > src/main/resources/application.properties
printf '\nmicrohooks.service.name=%s\nmicrohooks.broker.cluster=%s\n' \
    "$MICROHOOKS_SERVICE_NAME" "$MICROHOOKS_BROKER_CLUSTER" >> src/main/resources/application.properties
exec java -jar /app/app.jar "$@"

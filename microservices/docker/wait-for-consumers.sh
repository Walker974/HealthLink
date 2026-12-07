#!/bin/sh
set -eu
assigned() {
    /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:29092 \
        --describe --group "$1" --timeout 5000 2>/dev/null |
        awk -v group="$1" -v topic="$2" \
            '$1 == group && $2 == topic && $4 ~ /^[0-9]+$/ && $7 != "-" { found = 1 } END { exit !found }'
}
# A listening HTTP server does not prove the first latest-offset subscription exists.
for attempt in $(seq 1 60); do
    if assigned public-map-service hospital-service-Hospitals && \
       assigned public-map-service hospital-service-Equipment && \
       assigned maintenance-service hospital-service-Alerts && \
       assigned maintenance-service hospital-service-StaffAssignments; then
        echo 'Both Microhooks sinks have active Kafka assignments.'
        exit 0
    fi
    sleep 2
done
echo 'Timed out waiting for Microhooks Kafka subscriptions.' >&2
exit 1

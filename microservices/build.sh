#!/usr/bin/env bash
# Builds everything, in the right order:
#   1) the 4 Microhooks jars (from the professor's source code in ./microhooks)
#   2) the 3 services (Byte Buddy runs the Microhooks Builder while compiling them)
# Usage (from the "microservices" folder):  ./build.sh
set -euo pipefail
cd "$(dirname "$0")"

echo "== 1/2 Building Microhooks (core, builder, spring, kafka)"
for part in core builder containers/spring brokers/kafka; do
  (cd microhooks && ./gradlew -q -p "$part" jar)
done

echo "== 2/2 Building the services"
for service in hospital map maintenance; do
  echo "   - $service"
  # Run from the service's own folder: the Builder writes the lookup tables to ./.microhooks there
  (cd "$service" && ./gradlew -q build -x test)
done

echo "Done. Next: start the services (see README.md)."

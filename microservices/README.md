# HealthLink — Microservices with Microhooks

This folder is HealthLink rebuilt as **microservices** that share data through **Microhooks**,
Dr. Iraqi's framework ([github.com/oiraqi/microhooks](https://github.com/oiraqi/microhooks)).
The monolith in `../backend` is unchanged.

## Architecture

```
React PWA (:5173) ──REST──▶ API gateway (nginx, :8080)
                      ├─ /api/hospitals, /api/equipment ─▶ Hospital service     (:8081)  SOURCE
                      ├─ /api/map                       ─▶ Public map service   (:8082)  SINK (copies)
                      └─ /api/maintenance               ─▶ Maintenance service  (:8083)  CUSTOM SINK

Hospital service ──events──▶ Kafka ──events──▶ Public map service, Maintenance service
Each service has its own database: hospital_db, map_db, maintenance_db (database-per-service)
```

| Stream (Kafka topic) | Sent by | Received by | What |
|---|---|---|---|
| `hospital-service-Hospitals` | Hospital (`@Source`) | Map (`@Sink`) | public copy of each hospital |
| `hospital-service-Equipment` | Hospital (`@Source`) | Map (`@Sink`) | public copy of each machine |
| `hospital-service-Alerts` | Hospital (`@ProduceEventOnUpdate` rules + `EventProducer`) | Maintenance (`@CustomSink`) | `EquipmentDown`, `EquipmentRestored`, `EquipmentRetired` |

## Folder structure

Organised like the professor's XCommerce microservices repository (`catalog/`, `order/`, `customer/`):
one folder per microservice, named after its domain (DDD bounded context). Inside each one, the same
packages as his: `entities`, `repositories`, `rest`, `services`, plus `dtos` (as in his monolith) and the
Microhooks-specific `projections`, `events` and `config`.

```
microservices/
├── microhooks/            the professor's framework (Java code unchanged): core, builder, containers/spring, brokers/kafka
├── hospital/              source: hospitals + equipment        package ma.aui.csc.microservices.healthlink.hospital
├── map/                   sink: copies + citizen search        package ma.aui.csc.microservices.healthlink.map
├── maintenance/           custom sink: repair tickets          package ma.aui.csc.microservices.healthlink.maintenance
├── compose.yaml           Kafka, Kafka UI, PostgreSQL (3 databases), nginx gateway
├── gateway/nginx.conf     routing rules of the API gateway
├── postgres/init.sql      creates the 3 databases
├── build.sh               builds Microhooks, then the 3 services
└── scripts/seed.sh        demo data, loaded through the API
```

## Run it

**Requirements:** Docker Desktop and Java 17. Gradle downloads JDK 17 by itself if it is missing.

```bash
cd microservices

# 1. Infrastructure: Kafka, PostgreSQL, Kafka UI, gateway
docker compose up -d

# 2. Build Microhooks + the 3 services (about 1-2 minutes the first time)
./build.sh

# 3. Start the services, one terminal each. Start the sinks first the very first time:
#    a sink that starts later only receives the events sent after it first started.
cd map         && ./gradlew bootRun
cd maintenance && ./gradlew bootRun
cd hospital    && ./gradlew bootRun
#    Each service prints "<service-name> Started!" when Microhooks is connected.

# 4. Demo data, through the Hospital service's API
./scripts/seed.sh

# 5. The React PWA (from the repository root). Its /api calls go to the gateway (:8080).
cd ../frontend && npm install && npm run dev      # then open http://localhost:5173
```

The public pages (search, map, hospital page) read from the Public map microservice.
Staff sign-in (Keycloak) is not part of this branch yet.

**Useful pages**

| What | URL |
|---|---|
| The HealthLink PWA | http://localhost:5173 |
| Everything through the gateway | http://localhost:8080/api/... |
| Swagger: Hospital / Map / Maintenance | http://localhost:8081/swagger-ui.html · :8082 · :8083 |
| Kafka UI (see the events in each stream) | http://localhost:8090 |

**Stop:** `Ctrl+C` in each terminal, then `docker compose down` (add `-v` to also delete the data).

## Demo scenarios

```bash
# Citizens: hospitals with an available MRI, nearest first
curl "http://localhost:8080/api/map/hospitals?imagingType=MRI&lat=33.97&lng=-6.85"

# Use cases 1 + 2: a machine breaks. The map copy changes, and Maintenance opens a ticket by itself.
curl -X PATCH http://localhost:8080/api/equipment/1/status -H 'Content-Type: application/json' -d '{"status":"OUT_OF_SERVICE"}'
curl http://localhost:8080/api/map/hospitals/1
curl "http://localhost:8080/api/maintenance/work-orders?status=OPEN"

# Repair it: the ticket is resolved by itself
curl -X PATCH http://localhost:8080/api/equipment/1/status -H 'Content-Type: application/json' -d '{"status":"AVAILABLE"}'

# Use case 3: retire a machine. The manual EventProducer event cancels its tickets, and the map drops the copy.
curl -X DELETE http://localhost:8080/api/equipment/1 -H 'Content-Type: application/json' -d '{"reason":"Replaced"}'

# Eventual consistency: stop the map (Ctrl+C), change a status, start the map again.
# The map catches up with the missed events (it can take up to ~45 s for Kafka to hand the stream back).
```

## Where each concept is in the code

| Concept | File |
|---|---|
| Use case 1, source: `@Source` + projection | `hospital/.../entities/Hospital.java`, `Equipment.java`, `projections/*` |
| Use case 1, sink: `@Sink` (materialized view) | `map/.../entities/HospitalCopy.java`, `EquipmentCopy.java` |
| Use case 2, source: `@CustomSource`, `@Track`, `@ProduceEventOnUpdate` | `hospital/.../entities/Equipment.java` |
| Use case 2, sink: `@CustomSink`, `@ProcessEvent` | `maintenance/.../services/EquipmentAlertHandler.java` |
| Use case 3: injected `EventProducer` | `hospital/.../services/EquipmentService.java` (`retire`), `config/MicrohooksConfig.java` |
| Need-to-know principle | the projections: `internalNotes`, `serialNumber`, `purchaseCost` never leave the Hospital service |
| CQRS: commands vs queries | the Hospital service takes the commands; the map answers the queries from its copies |
| Frontend on the read side | `frontend/src/features/availability/api.ts` calls `/api/map/...` |
| API gateway | `gateway/nginx.conf` |
| Database-per-service | `postgres/init.sql`, `spring.datasource.url` in each service |

## Notes on Microhooks (found while building, all handled without changing the framework's Java code)

1. **Spring Boot 3.5, not 4.** Microhooks was built against Spring Boot 3.
2. **`@Id` declared in each class.** The Builder only finds an `@Id` written directly in the class,
   not one inherited from a parent class like the monolith's `BaseEntity`.
3. **No `java.time` fields in source entities.** Microhooks turns the entity into JSON with a plain
   Jackson `ObjectMapper` that cannot handle `Instant` / `LocalDate`.
4. **`ReliableSinkRepository` (map).** Microhooks' `SpringSinkRepository.update` always returns
   `false`, so every update tried to re-create the copy and logged an error. We replaced the bean with
   our own `@Primary` one, using Spring's IoC.
5. **`MicrohooksEarlyContextLoader` (maintenance).** With Spring, a `@CustomSink` registers
   itself before Microhooks has loaded its lookup tables. A `BeanFactoryPostProcessor` loads them first.
6. **`@Autowired` on the custom sink's constructor.** Byte Buddy adds a second, hidden constructor,
   so Spring must be told which one to use.
7. **Build files only:** `microhooks/brokers/kafka/lib/build.gradle` uses `archiveBaseName` instead of the old `baseName` (removed in Gradle 8), and the Microhooks parts compile with Java 17 (their Lombok 1.18.22 does not work with newer compilers). Gradle downloads Java 17 if it is missing. The services use the Byte Buddy plugin 1.17.8 (1.14.5 does not know Java 22+), and its generated classes target Java 17.
   instead of the old `baseName` (removed in Gradle 8). One Gradle wrapper (8.14.3) builds all four parts.
8. **Normal log noise:** sink-only services print a `FileNotFoundException ... source/ids.bin` at
   startup. It is Microhooks reporting that the service has no source entities.

# HealthLink: audit and security study guide

Based on the current project source. Read one numbered section at a time, then practise the questions at the end.

## 1. The explanation to start with

“Keycloak authenticates the user and issues a signed access token. Spring Security validates that token and enforces role permissions. HealthLink then checks the user's active staff assignment and hospital or department. When an authorized operation succeeds, the business service saves an audit record in the same database transaction as the change.”

Authentication answers **who is calling?** Authorization answers **may this caller perform this operation on this resource?** Audit answers **what committed business operation happened, when, and by whom?**

## 2. One request, from browser to database

Use `POST /api/equipment` as your example:

1. The user signs in through Keycloak using the frontend's Authorization Code flow with PKCE.
2. The browser sends an **access token** in `Authorization: Bearer ...`.
3. Spring's resource-server support extracts and verifies the JWT. The controller does not process the password or verify the signature itself.
4. The role converter translates `HOSPITAL_MANAGER` from the token into Spring's `ROLE_HOSPITAL_MANAGER` authority.
5. The HTTP authorization rule allows that role to call this POST endpoint.
6. The service's `@PreAuthorize` checks the role again at the business-service boundary.
7. `EquipmentService.register()` finds the active department. `StaffAccess.requireHospitalManager()` resolves the caller's staff profile and checks the department's hospital against their assignment.
8. The service finds an active imaging type and saves the equipment.
9. It calls `audit.record(EQUIPMENT_REGISTERED, ...)`, passing the staff member resolved by the server.
10. Equipment and audit data are flushed and the transaction commits. The controller returns `201 Created` with a `Location` header.

The transaction is managed through Spring's service proxy. The exact order in which Spring's method-security and transaction interceptors run should not be your argument; the important guarantees are service authorization and a shared transaction for the business and audit writes.

## 3. The three files in common/security

### SecurityConfig.java: the HTTP rules

`@Configuration` defines Spring beans. `@EnableMethodSecurity` enables annotations such as `@PreAuthorize` on Spring-managed service methods.

`securityFilterChain()` returns a `SecurityFilterChain`: filters that process matching requests before a controller is called.

| Configuration | Meaning in this project |
| --- | --- |
| `oauth2ResourceServer(...jwt...)` | Use Spring's JWT bearer-token authentication support. |
| `SessionCreationPolicy.STATELESS` | The API does not use an HTTP session to retain the caller's authentication between requests. Each protected request supplies its token. Keycloak can still maintain its own login session. |
| `requestMatchers(...).hasRole(...)` | Restrict a particular HTTP method and path to a role. GET and POST on the same path can have different rules. |
| `permitAll()` | Authentication is not required for that route. An invalid bearer token supplied voluntarily can still be rejected by the authentication filter. |
| `anyRequest().denyAll()` | Routes not explicitly allowed are denied. Matcher order matters: the first matching rule applies. |
| Disabled form login and HTTP Basic | Password forms and Basic credentials are not API login mechanisms. |
| Disabled Spring logout | The API does not provide session logout; the frontend performs Keycloak logout. |
| Error dispatcher allowed | Error rendering is not independently blocked by the route rules. This does not make the original protected operation public. |

Public routes include availability searches, the imaging catalog, selected organization reads, and Swagger/OpenAPI. Platform administration does not automatically inherit hospital-staff permissions; there is no configured role hierarchy.

`corsConfigurationSource()` parses allowed origins from configuration and permits GET, POST, PATCH and OPTIONS on `/api/**`, with specific allowed headers. It exposes the `Location` response header. **CORS is a browser cross-origin policy, not authentication:** a non-browser client must still satisfy token and access checks.

CSRF protection is disabled for this API because authentication is supplied explicitly in a bearer header, rather than an automatically attached authentication cookie. “Stateless” alone is not a sufficient reason to disable CSRF. A future switch to cookie authentication would require reassessment. This setting does not protect against XSS.

### KeycloakRoleConverter.java: token roles become Spring authorities

The converter reads `realm_access.roles`, checks that its shape is a collection, keeps only strings matching the five `StaffRole` enum names, removes duplicates, and creates `SimpleGrantedAuthority` objects.

```text
JWT: realm_access.roles = ["HOSPITAL_MANAGER"]
Spring: authority = ROLE_HOSPITAL_MANAGER
Check: hasRole('HOSPITAL_MANAGER')
```

`hasRole` adds the `ROLE_` prefix during its check. `hasAuthority('ROLE_HOSPITAL_MANAGER')` would check the exact authority string. Do not add the prefix twice.

The converter does not validate signatures, issue tokens, load a staff profile, or accept arbitrary OAuth scopes as application roles. Malformed or missing role claims produce no application authorities. A token can be authenticated while lacking permission to perform an operation.

### StaffAccess.java: enforce organizational boundaries

`currentStaff()` performs these steps:

1. Read `SecurityContextHolder`, which contains the authentication established for the current request.
2. Require an authenticated `JwtAuthenticationToken`.
3. Require a nonblank JWT subject, `sub`.
4. Find an active `StaffMember` whose `keycloakSubject` equals that subject.
5. Require a token authority matching the local profile's role.

The subject is the immutable Keycloak user ID. A username or email can change and is not used as the authorization lookup key. The earlier missing-`sub` problem therefore prevented staff resolution even when the token contained the correct role.

| Method | Additional responsibility |
| --- | --- |
| `hasRole(role)` | Token-role check without requiring a local profile; supports initial platform-admin provisioning. |
| `requireRole(role)` | Require a valid profile with this exact local role. |
| `requireHospitalManager(id)` | Delegate to the hospital-role check for a manager. |
| `requireHospitalRole(id, role)` | Require this role and an active assigned hospital matching the supplied hospital ID. |
| `requireHospitalStaff(id)` | Require an active profile assigned to the active matching hospital. Callers also apply their relevant role rules. |
| `requireDepartmentOperator(department)` | Require an operator assigned to that active department and its active hospital. |
| `requireEquipmentAccess(equipment)` | Operators are restricted to their active department; managers and technicians to their active hospital. |
| `inHospital(staff, id)` | Private helper comparing hospital IDs and checking that the assigned hospital is active. |
| `denied()` | Create the access-denied exception used by these checks. |

For example, a manager of Hospital A cannot register equipment in Hospital B merely by changing `departmentId` in the request. The service derives the target hospital from the database department and compares it with the caller's assignment.

`currentStaff()` itself does not check all resource conditions: its callers must choose the appropriate hospital/department helper. A generic `.authenticated()` route alone does not establish hospital access.

## 4. Where JWT validation actually happens

`application.properties` supplies issuer, JWK-set URL, and required audience. Spring Boot configures the JWT decoder; your three security classes do not implement cryptographic validation manually.

| Claim/check | Explanation |
| --- | --- |
| Signature | Verify with Keycloak's public signing key; decoding Base64 alone proves nothing. |
| `iss` | Token must come from the configured HealthLink issuer. |
| `aud` | Token must target `healthlink-api`. |
| `exp`, `nbf` | Validate expiry and, when present, the not-before time, subject to configured/default clock tolerance. |
| `sub` | Used by HealthLink to resolve the local staff identity. |
| `realm_access.roles` | Used by the custom converter to establish application authorities. |

JWT payloads are readable; signing does not encrypt them. The API uses public keys and does not need the Keycloak administrator password to validate user tokens. Keys can be cached, so validation does not require a call to Keycloak for every request. Staff authorization still involves local database reads.

In Docker, the issuer remains the browser-facing `http://localhost:8180/realms/healthlink`; the JWK URL uses the internal `http://keycloak:8080/.../certs` address. These settings serve different purposes.

## 5. Every file in the audit module

| File | Responsibility |
| --- | --- |
| `AuditAction.java` | Names the six supported events: equipment registered, fault reported, repair accepted, completed, verified and rejected. |
| `AuditRecord.java` | Represents one historical event, with a UUID and server-generated timestamp. Its constructor copies the resource IDs, actor identity and role, before/after statuses, and details. |
| `AuditRecordRepository.java` | Custom repository exposing `append()` and a paginated history query. It does not expose general update/delete methods. |
| `AuditService.java` | `record()` appends inside an existing transaction. `history()` authorizes the reader before querying history. |
| `AuditDtos.java` | Defines the immutable `AuditResponse` record sent to clients. |
| `AuditMapper.java` | MapStruct generates entity-to-response mapping. Spring injects the generated mapper; unmapped target fields fail compilation. |
| `AuditController.java` | Exposes GET `/api/equipment/{equipmentId}/history`; delegates to the service. It provides no endpoint for clients to submit, modify or delete audit records. |

### What one record contains

For a fault on equipment 1, the record includes `FAULT_REPORTED`, equipment ID, hospital ID, work-order ID, the operator's Keycloak subject, staff ID, role, previous equipment status, new equipment status, work-order statuses and technical notes.

`actorSubject`, `actorStaffId` and `actorRole` are copied from a server-resolved staff member, not accepted as request fields. Changing a user's role later does not rewrite their historical role snapshot. The constructor accepts an actor parameter, so the guarantee depends on trusted business-service callers resolving it correctly; AuditService does not independently authenticate that parameter.

IDs and role values are stored as snapshots rather than JPA relationships to mutable entities. This avoids history depending on a later role change or a cascade delete. The audit table does not extend `BaseEntity`: it has no soft-delete flag, mutable last-modified metadata or optimistic-lock version.

`occurredAt` is captured with `Instant.now()` when the record is constructed; it is not a database commit timestamp. UUIDs can be generated independently across application instances, but their value does not establish chronological order.

`@Service`, `@Repository` and `@Component` make their classes Spring-managed components. Lombok's `@RequiredArgsConstructor` generates constructors for final dependencies so Spring can inject them. The class-level `@Transactional(readOnly = true)` supplies the default transaction behavior for reads; it is not an authorization check or an absolute prohibition on every possible write.

### Why AbstractAuditable is insufficient

`BaseEntity` inherits created-by/date and last-modified-by/date metadata. These tell you who created a row and who last changed it. They do not retain every intermediate operation or explain a repair rejection.

`JpaAuditingConfig.auditorProvider()` resolves the active staff profile from the JWT subject for JPA metadata. It is not the component that creates the operational audit timeline, and it does not perform StaffAccess's full role and resource checks.

`@Lazy` defers repository resolution at injection. The repository's EntityGraph fetches the associations used for staff checks. Its flush-mode query hint prevents that lookup from triggering an automatic flush during auditing; it does not authorize a user or act as a cache.

## 6. Transactional consistency and immutability

Business-service write methods use `@Transactional`. Both `AuditService.record()` and repository `append()` use `Propagation.MANDATORY`: an existing transaction is required; they do not start an independent one. Calls through the Spring proxies fail if no transaction exists.

```text
One transaction:
    change equipment
    create/update work order
    append audit record
    commit everything
```

An audit persistence failure propagates and rolls back the business change. A later transaction failure rolls back the audit insert too. `flush()` sends pending writes to the database and detects constraints/version conflicts, but **flush is not commit**. A successful flush can still be rolled back.

This guarantee applies to the instrumented service paths. New business write paths must explicitly call `audit.record()`; there is no database trigger automatically generating an audit event for every equipment update.

The design deliberately uses the same transaction instead of `REQUIRES_NEW`, which could commit an audit entry independently of a business transaction that later fails. Logging failed attempts is a separate concern.

There are several protection layers:

- No setters on the audit entity; columns are marked `updatable = false`.
- Hibernate `@Immutable` prevents ordinary dirty-checked updates to loaded audit entities. This annotation alone does not stop every form of SQL mutation or deletion.
- A custom repository exposes append and read operations.
- PostgreSQL triggers from migration V2 reject UPDATE, DELETE and TRUNCATE, including ordinary direct SQL attempts.

This is append-only operational history under those database protections. It is not a cryptographic chain or proof against a database owner/superuser who can change the protections. No digital signatures, external immutable archive or hash chaining are implemented.

## 7. The full repair timeline

| Operation | Work order after operation | Equipment after operation | Audit action |
| --- | --- | --- | --- |
| Register equipment | None | AVAILABLE | EQUIPMENT_REGISTERED |
| Operator reports fault | OPEN | OUT_OF_SERVICE | FAULT_REPORTED |
| Technician accepts | IN_PROGRESS | UNDER_MAINTENANCE | REPAIR_ACCEPTED |
| Assigned technician completes | AWAITING_VERIFICATION | UNDER_MAINTENANCE | REPAIR_COMPLETED |
| Independent manager verifies | VERIFIED | AVAILABLE | REPAIR_VERIFIED |
| Manager rejects a pending repair | IN_PROGRESS | UNDER_MAINTENANCE | REPAIR_REJECTED |

`WorkOrderService.finish()` appends the audit entry, flushes changes, publishes a status-change event when the equipment status actually differs, and maps the response. Transactional event listeners process status notifications/cache invalidation after commit. **Audit writes happen inside the transaction, not in an after-commit notification listener.** An audit event can exist even when equipment status stays the same, such as repair completion.

Optimistic locking uses `@Version` and the client's expected version to reject stale changes. A database uniqueness constraint additionally prevents two open work orders for one machine. The domain model rejects invalid transitions and prevents the repairer from verifying or rejecting their own repair, even after a role change.

## 8. Reading and protecting history

The HTTP rule and `@PreAuthorize` require a hospital-staff role. The service finds the equipment, calls `requireEquipmentAccess()`, then executes the repository query.

The query filters by equipment ID, orders by `occurredAt ASC, id ASC`, applies offset/limit, and separately counts records. It returns oldest events first. UUID provides an ordering tie-breaker, not a guaranteed causal order for identical timestamps. Page numbering is zero-based and size must be 1–100. An index on equipment ID, timestamp and UUID supports this access pattern.

Deactivated equipment can still have readable history because this read path does not filter it out. Caller assignment and the relevant organization checks must still pass. Neither a citizen nor an unrelated hospital manager can read the history. PLATFORM_ADMIN alone does not grant this endpoint's staff role.

## 9. Professor questions to practise

| Question | Answer to practise |
| --- | --- |
| Why Keycloak and Spring Security together? | Keycloak handles authentication/token issuance; Spring Security protects this API using those tokens. |
| Is checking a role enough? | No. A manager role must be combined with the active local profile and target hospital check. |
| Why repeat roles in Keycloak and the database? | Keycloak supplies token authority; the local profile supplies organizational scope and must agree with that authority. They are provisioned separately today. |
| Why both URL rules and service annotations? | URL rules protect HTTP entry points; service annotations protect business methods reached through Spring proxies. |
| Will PreAuthorize run on a private/self-invoked method? | Proxy-based checks do not intercept ordinary calls within the same object. Current externally invoked service entry methods are annotated. |
| What is SecurityContextHolder? | The holder for the current execution's authentication; normally thread-bound in this servlet app, not one shared logged-in user for the whole application. |
| What is 401 versus 403? | Missing/invalid authentication normally produces 401; authenticated access denied produces 403. In this app a missing sub during staff resolution also produces 403. |
| What does 404 mean? | A referenced resource was not found, such as a missing imaging catalog code. It does not necessarily mean the endpoint is absent. |
| What does 409 mean? | A conflict such as a stale version, duplicate open repair, invalid transition or unique-key conflict. |
| Does logout immediately invalidate an issued JWT? | This API validates JWTs locally and does not introspect every request. A copied unexpired JWT may remain usable; local staff deactivation can additionally block profile-dependent operations. |
| Why not trust actor ID or hospital ID from React? | A client can change its request. The server derives identity from validated authentication and derives resource ownership from its database. |
| Are JWTs secret/encrypted? | Access tokens must be protected as bearer credentials, but JWT payloads are readable; the signature authenticates their integrity. |
| Can the platform administrator do everything? | No role hierarchy grants that. Initial admin provisioning can work without a local profile, but hospital workflows require their explicit roles and assignments. |
| Does audit record every request? | No. It explicitly records the six instrumented equipment/repair events. It does not automatically cover login failures, denied requests, every read, or all organization/staff/catalog changes. |
| Why not use logging instead? | Application logs support diagnostics; this audit table is structured, access-controlled business history tied transactionally to committed changes. |
| Why no REQUIRES_NEW for audit? | We need the business change and its audit entry to commit or roll back together. |
| Is audit asynchronous? | Audit persistence is synchronous in the business transaction. Selected notifications are handled after commit. |
| What is PKCE for? | It binds the authorization-code exchange to the browser that initiated login, using a code verifier and its challenge. It does not establish hospital permissions. |
| Does a valid signature make every token acceptable? | No. Issuer, lifetime and API audience must also pass, followed by role and resource-access checks. |
| Can local development HTTP be used unchanged in production? | A deployed application needs HTTPS and production identity-server settings; bearer tokens must be protected in transit. |
| Can a failed operation leave a success audit? | Normal transactional failures roll back the inserted record. The module is designed to record committed operations, not unsuccessful attempts. |
| Does Immutable alone prevent deletion? | No. Repository design and PostgreSQL triggers provide additional protection. |
| Is this event sourcing? | No. Current state is stored in equipment/work-order tables; it is not rebuilt from audit events. |
| Can you guarantee legal compliance or absolute tamper-proof history? | No. Explain the implemented controls and their privilege/coverage limits; these do not establish compliance by themselves. |

## 10. Existing evidence and a short demonstration

The security integration tests use real signed test JWTs with a local JWK server. They cover invalid signatures, issuer/audience/expiry, roles, staff assignment and organization isolation. Work-order tests cover audit rollback, concurrency, independent verification, history access and notification timing. PostgreSQL migration tests exercise database triggers against direct update/delete/truncate attempts. H2 tests alone do not prove PostgreSQL trigger enforcement. This guide describes inspected tests; it does not report a new test run.

For a demonstration, show your registered equipment's history as an authorized manager. Explain `EQUIPMENT_REGISTERED`, its actor snapshot and timestamp. Walk through the source of `EquipmentService.register()` and `AuditService.record()`. Use the existing tests to illustrate denied cross-hospital access and rollback without changing live data.

## Source map and official references

Project sources are under `backend/src/main/java/ma/aui/csc/monolith/healthlink/`:

- [SecurityConfig.java](<C:/Users/ASUS/Desktop/AUI/Courses/Summer 2026/CSC 3374/Handson/HealthLink/backend/src/main/java/ma/aui/csc/monolith/healthlink/common/security/SecurityConfig.java>)
- [KeycloakRoleConverter.java](<C:/Users/ASUS/Desktop/AUI/Courses/Summer 2026/CSC 3374/Handson/HealthLink/backend/src/main/java/ma/aui/csc/monolith/healthlink/common/security/KeycloakRoleConverter.java>)
- [StaffAccess.java](<C:/Users/ASUS/Desktop/AUI/Courses/Summer 2026/CSC 3374/Handson/HealthLink/backend/src/main/java/ma/aui/csc/monolith/healthlink/common/security/StaffAccess.java>)
- [AuditService.java](<C:/Users/ASUS/Desktop/AUI/Courses/Summer 2026/CSC 3374/Handson/HealthLink/backend/src/main/java/ma/aui/csc/monolith/healthlink/audit/service/AuditService.java>)
- [AuditRecord.java](<C:/Users/ASUS/Desktop/AUI/Courses/Summer 2026/CSC 3374/Handson/HealthLink/backend/src/main/java/ma/aui/csc/monolith/healthlink/audit/data/entity/AuditRecord.java>)
- [AuditRecordRepository.java](<C:/Users/ASUS/Desktop/AUI/Courses/Summer 2026/CSC 3374/Handson/HealthLink/backend/src/main/java/ma/aui/csc/monolith/healthlink/audit/data/repository/AuditRecordRepository.java>)
- [PostgreSQL audit triggers](<C:/Users/ASUS/Desktop/AUI/Courses/Summer 2026/CSC 3374/Handson/HealthLink/backend/src/main/resources/db/migration/postgresql/V2__maintenance_and_audit.sql>)
- [WorkOrderService.java](<C:/Users/ASUS/Desktop/AUI/Courses/Summer 2026/CSC 3374/Handson/HealthLink/backend/src/main/java/ma/aui/csc/monolith/healthlink/maintenance/service/WorkOrderService.java>)
- [JWT resource server](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html)
- [Spring transaction propagation](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/tx-propagation.html)
- [Spring CSRF protection](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html)

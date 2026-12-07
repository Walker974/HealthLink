package ma.aui.csc.monolith.healthlink.maintenance;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import ma.aui.csc.monolith.healthlink.HealthLinkApplication;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import ma.aui.csc.monolith.healthlink.availability.data.AvailabilityDtos.NearbyHospitalResponse;
import ma.aui.csc.monolith.healthlink.availability.data.repository.NearbyAvailabilityQuery;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import static org.assertj.core.api.Assertions.*;

/** Opt-in tests only accept a disposable database with this explicit name prefix. */
@EnabledIfEnvironmentVariable(named = "HEALTHLINK_POSTGRES_TEST_URL", matches = ".+")
class PostgresMigrationTests {
    private DataSource dataSource;
    private String schema;

    @BeforeEach
    void createIsolatedSchema() throws SQLException {
        String url = System.getenv("HEALTHLINK_POSTGRES_TEST_URL");
        if (!url.matches("jdbc:postgresql://[^/]+/healthlink_maintenance_test_[a-z0-9]+")) {
            throw new IllegalArgumentException("PostgreSQL migration tests require a disposable healthlink_maintenance_test_* database");
        }
        dataSource = new DriverManagerDataSource(url, System.getenv("HEALTHLINK_POSTGRES_TEST_USER"),
                System.getenv("HEALTHLINK_POSTGRES_TEST_PASSWORD"));
        schema = "test_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
        }
    }

    @AfterEach
    void dropOnlyThisTestSchema() throws SQLException {
        if (schema != null && schema.matches("test_[a-f0-9]{32}")) {
            try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    @Test
    void freshMigrationsEnforceSingleOpenOrderAndAppendOnlyHistory() throws Exception {
        assertThat(flyway(false).migrate().migrationsExecuted).isEqualTo(4);
        try (var connection = connection(); var statement = connection.createStatement()) {
            statement.execute("INSERT INTO regions(id, code, name) VALUES (1, 'DEMO', 'Demo region')");
            statement.execute("INSERT INTO hospitals(id, code, name, city, address, region_id) VALUES (1, 'DEMO', 'Demo hospital', 'Fes', 'Demo', 1)");
            statement.execute("INSERT INTO departments(id, code, name, hospital_id) VALUES (1, 'RAD', 'Radiology', 1)");
            statement.execute("INSERT INTO equipment(id, serial_number, model, status, status_updated_at, department_id, imaging_type_id) "
                    + "VALUES (1, 'DEMO', 'Demo', 'OUT_OF_SERVICE', CURRENT_TIMESTAMP, 1, (SELECT id FROM imaging_types WHERE code = 'MRI'))");
            statement.execute("INSERT INTO staff_members(id, full_name, email, keycloak_subject, role, hospital_id, department_id) "
                    + "VALUES (1, 'Demo Operator', 'operator@example.test', 'operator', 'RADIOLOGY_OPERATOR', 1, 1)");
            statement.execute("INSERT INTO staff_members(id, full_name, email, keycloak_subject, role, hospital_id) "
                    + "VALUES (2, 'Demo Technician', 'tech@example.test', 'tech', 'MAINTENANCE_TECHNICIAN', 1),"
                    + "(3, 'Demo Manager', 'manager@example.test', 'manager', 'HOSPITAL_MANAGER', 1)");
            statement.execute("INSERT INTO work_orders(id, equipment_id, reporter_id, status, description, reported_at, open_equipment_id) "
                    + "VALUES (1, 1, 1, 'OPEN', 'Fault', CURRENT_TIMESTAMP, 1)");
            assertThatThrownBy(() -> statement.execute("INSERT INTO work_orders(id, equipment_id, reporter_id, status, description, reported_at, open_equipment_id) "
                    + "VALUES (2, 1, 1, 'OPEN', 'Duplicate', CURRENT_TIMESTAMP, 1)"))
                    .isInstanceOf(SQLException.class).extracting(exception -> ((SQLException) exception).getSQLState()).isEqualTo("23505");
            assertThatThrownBy(() -> statement.execute("UPDATE work_orders SET status = 'VERIFIED', repairer_id = 2, verifier_id = 2, "
                    + "verified_at = CURRENT_TIMESTAMP, open_equipment_id = NULL WHERE id = 1"))
                    .isInstanceOf(SQLException.class).extracting(exception -> ((SQLException) exception).getSQLState()).isEqualTo("23514");
            statement.execute("UPDATE work_orders SET status = 'VERIFIED', repairer_id = 2, verifier_id = 3, "
                    + "verified_at = CURRENT_TIMESTAMP, open_equipment_id = NULL WHERE id = 1");
            statement.execute("INSERT INTO work_orders(id, equipment_id, reporter_id, status, description, reported_at, open_equipment_id) "
                    + "VALUES (2, 1, 1, 'OPEN', 'New fault', CURRENT_TIMESTAMP, 1)");

            statement.execute("INSERT INTO audit_records(id, occurred_at, action, equipment_id, hospital_id, actor_subject, actor_staff_id, "
                    + "actor_role, equipment_status, details) VALUES ('" + UUID.randomUUID()
                    + "', CURRENT_TIMESTAMP, 'FAULT_REPORTED', 1, 1, 'operator', 1, 'RADIOLOGY_OPERATOR', 'OUT_OF_SERVICE', 'Fault')");
            for (String mutation : new String[]{"UPDATE audit_records SET details = 'tampered'", "DELETE FROM audit_records", "TRUNCATE audit_records"}) {
                assertThatThrownBy(() -> statement.execute(mutation)).isInstanceOf(SQLException.class)
                        .hasMessageContaining("append-only");
            }
            try (var result = statement.executeQuery("SELECT COUNT(*) FROM audit_records")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getInt(1)).isEqualTo(1);
            }
        }
    }

    @Test
    void nearbySearchRanksWorkingServicesByPostgisDistance() throws Exception {
        flyway(false).migrate();
        var single = new SingleConnectionDataSource(System.getenv("HEALTHLINK_POSTGRES_TEST_URL"),
                System.getenv("HEALTHLINK_POSTGRES_TEST_USER"), System.getenv("HEALTHLINK_POSTGRES_TEST_PASSWORD"), true);
        try {
            try (var statement = single.getConnection().createStatement()) {
                // PostGIS functions live in the public schema; the test tables live in the isolated schema.
                statement.execute("SET search_path TO " + schema + ", public");
                statement.execute("INSERT INTO regions(id, code, name) VALUES (1, 'DEMO', 'Demo region')");
                statement.execute("INSERT INTO hospitals(id, code, name, city, address, region_id, latitude, longitude) VALUES "
                        + "(1, 'RABAT', 'Rabat demo', 'Rabat', 'Demo', 1, 34.02, -6.84),"
                        + "(2, 'FES', 'Fes demo', 'Fes', 'Demo', 1, 34.03, -5.00),"
                        + "(3, 'CASA', 'Casablanca demo', 'Casablanca', 'Demo', 1, 33.57, -7.59),"
                        + "(4, 'NOWHERE', 'No location yet', 'Rabat', 'Demo', 1, NULL, NULL)");
                statement.execute("INSERT INTO departments(id, code, name, hospital_id) VALUES "
                        + "(1, 'RAD', 'Radiology', 1), (2, 'RAD', 'Radiology', 2), (3, 'RAD', 'Radiology', 3), (4, 'RAD', 'Radiology', 4)");
                long mri = new JdbcTemplate(single).queryForObject("SELECT id FROM imaging_types WHERE code = 'MRI'", Long.class);
                long ct = new JdbcTemplate(single).queryForObject("SELECT id FROM imaging_types WHERE code = 'CT'", Long.class);
                statement.execute("INSERT INTO equipment(id, serial_number, model, status, status_updated_at, department_id, imaging_type_id) VALUES "
                        + "(1, 'R1', 'Demo', 'AVAILABLE', CURRENT_TIMESTAMP, 1, " + mri + "),"
                        + "(2, 'F1', 'Demo', 'AVAILABLE', CURRENT_TIMESTAMP, 2, " + mri + "),"
                        + "(3, 'F2', 'Demo', 'AVAILABLE', CURRENT_TIMESTAMP, 2, " + mri + "),"
                        + "(4, 'C1', 'Demo', 'OUT_OF_SERVICE', CURRENT_TIMESTAMP, 3, " + mri + "),"
                        + "(5, 'N1', 'Demo', 'AVAILABLE', CURRENT_TIMESTAMP, 4, " + mri + "),"
                        + "(6, 'C2', 'Demo', 'AVAILABLE', CURRENT_TIMESTAMP, 3, " + ct + ")");
            }
            var query = new NearbyAvailabilityQuery(new JdbcTemplate(single));

            var withinWideRadius = query.find("MRI", 34.00, -6.85, 300_000, 10);
            assertThat(withinWideRadius).extracting(NearbyHospitalResponse::hospitalId).containsExactly(1L, 2L);
            assertThat(withinWideRadius.get(0).distanceKm()).isLessThan(5);
            assertThat(withinWideRadius.get(1).distanceKm()).isBetween(150.0, 200.0);
            assertThat(withinWideRadius.get(1).availableCount()).isEqualTo(2);

            assertThat(query.find("MRI", 34.00, -6.85, 50_000, 10))
                    .extracting(NearbyHospitalResponse::hospitalId).containsExactly(1L);
            assertThat(query.find("CT", 34.00, -6.85, 300_000, 10))
                    .extracting(NearbyHospitalResponse::hospitalId).containsExactly(3L);
        } finally {
            single.destroy();
        }
    }

    @Test
    void baseliningPreservesLegacyDataAndAddsVersions() throws Exception {
        try (var connection = connection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/postgresql/V1__original_schema.sql"));
            try (var statement = connection.createStatement()) {
                statement.execute("INSERT INTO regions(id, code, name) VALUES (111, 'LEGACY', 'Preserved region')");
                statement.execute("INSERT INTO imaging_types(id, code, name, active) VALUES "
                        + "(1, 'MRI', 'Existing MRI name', FALSE), (2, 'PET_CT', 'Existing PET-CT', TRUE)");
            }
        }
        assertThat(flyway(true).migrate().migrationsExecuted).isEqualTo(3);
        try (var connection = connection(); var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT name, version FROM regions WHERE id = 111")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getString(1)).isEqualTo("Preserved region");
            assertThat(result.getLong(2)).isZero();
        }
        try (var connection = connection(); var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT id, name, active FROM imaging_types WHERE code = 'MRI'")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getLong(1)).isEqualTo(1);
            assertThat(result.getString(2)).isEqualTo("Existing MRI name");
            assertThat(result.getBoolean(3)).isFalse();
        }
        try (var connection = connection(); var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT COUNT(*) FROM imaging_types WHERE active = TRUE AND code IN ('CT', 'XRAY', 'US', 'PET_CT')")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getInt(1)).isEqualTo(4);
        }
        assertThat(flyway(false).migrate().migrationsExecuted).isZero();
    }

    @Test
    void existingSchemasRequireExplicitBaselineOptIn() throws Exception {
        try (var connection = connection(); var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE sentinel (id BIGINT PRIMARY KEY)");
        }
        assertThatThrownBy(() -> flyway(false).migrate()).hasMessageContaining("non-empty");
    }

    @Test
    void migratedSchemaPassesProductionHibernateValidation() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("isolated-postgres-test", Map.of(
                "spring.datasource.url", System.getenv("HEALTHLINK_POSTGRES_TEST_URL") + "?currentSchema=" + schema,
                "spring.datasource.username", System.getenv("HEALTHLINK_POSTGRES_TEST_USER"),
                "spring.datasource.password", System.getenv("HEALTHLINK_POSTGRES_TEST_PASSWORD"),
                "spring.flyway.default-schema", schema,
                "spring.flyway.schemas", schema,
                "spring.flyway.baseline-on-migrate", "false",
                "spring.jpa.hibernate.ddl-auto", "validate",
                "server.port", "0",
                "logging.level.root", "WARN")));
        try (var context = new SpringApplicationBuilder(HealthLinkApplication.class).environment(environment).run()) {
            assertThat(context.getBean(jakarta.persistence.EntityManagerFactory.class).isOpen()).isTrue();
        }
    }

    private Flyway flyway(boolean baseline) {
        return Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration/postgresql").baselineOnMigrate(baseline).baselineVersion("1")
                .cleanDisabled(true).load();
    }

    private Connection connection() throws SQLException {
        Connection connection = dataSource.getConnection();
        connection.setSchema(schema);
        return connection;
    }
}

package db.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Phase2BFlywayMigrationTest {

    private static DataSource newH2MySqlDataSource() {
        String dbName = "flyway_p2b_" + UUID.randomUUID().toString().replace("-", "");
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:" + dbName + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        ds.setUsername("sa");
        ds.setPassword("");
        return ds;
    }

    private static Flyway flyway(DataSource ds) {
        return Flyway.configure()
                .dataSource(ds)
                .locations("classpath:db/migration")
                .load();
    }

    @Test
    void v5SupportsMultipleInstitutionMembershipsAndRejectsDuplicatesAndBadFks() {
        DataSource ds = newH2MySqlDataSource();
        flyway(ds).migrate();
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        jdbc.update("INSERT INTO users (email, password_hash, full_name, status) VALUES ('u1@inst.org', '$argon2id$hash', 'User One', 'ACTIVE')");
        Long userId = jdbc.queryForObject("SELECT id FROM users WHERE email = 'u1@inst.org'", Long.class);

        jdbc.update("INSERT INTO institutions (code, name, status) VALUES ('INST-1', 'Inst One', 'ACTIVE')");
        jdbc.update("INSERT INTO institutions (code, name, status) VALUES ('INST-2', 'Inst Two', 'ACTIVE')");
        Long inst1 = jdbc.queryForObject("SELECT id FROM institutions WHERE code = 'INST-1'", Long.class);
        Long inst2 = jdbc.queryForObject("SELECT id FROM institutions WHERE code = 'INST-2'", Long.class);

        jdbc.update("INSERT INTO user_institutions (user_id, institution_id, status, is_primary) VALUES (?, ?, 'ACTIVE', TRUE)", userId, inst1);
        jdbc.update("INSERT INTO user_institutions (user_id, institution_id, status, is_primary) VALUES (?, ?, 'ACTIVE', FALSE)", userId, inst2);

        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM user_institutions WHERE user_id = ?", Integer.class, userId);
        assertThat(count).isEqualTo(2);

        // Duplicate membership rejected
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO user_institutions (user_id, institution_id, status) VALUES (?, ?, 'ACTIVE')", userId, inst1
        )).isInstanceOf(Exception.class);

        // Invalid user FK rejected
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO user_institutions (user_id, institution_id, status) VALUES (99999, ?, 'ACTIVE')", inst1
        )).isInstanceOf(Exception.class);

        // Invalid institution FK rejected
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO user_institutions (user_id, institution_id, status) VALUES (?, 99999, 'ACTIVE')", userId
        )).isInstanceOf(Exception.class);
    }

    @Test
    void v6CreatesTokensMfaEventsAndSpringSessionWithConstraintsAndCascade() {
        DataSource ds = newH2MySqlDataSource();
        Flyway fw = flyway(ds);
        MigrateResult firstRun = fw.migrate();
        assertThat(firstRun.migrationsExecuted).isGreaterThanOrEqualTo(8);

        // Duplicate migration execution prevention
        MigrateResult secondRun = fw.migrate();
        assertThat(secondRun.migrationsExecuted).isZero();

        JdbcTemplate jdbc = new JdbcTemplate(ds);

        // Migration ordering verified in flyway_schema_history
        List<String> versions = jdbc.queryForList(
                "SELECT \"version\" FROM \"flyway_schema_history\" WHERE \"success\" = TRUE AND \"version\" IS NOT NULL ORDER BY \"installed_rank\"",
                String.class
        );
        assertThat(versions).containsSequence("1", "2", "3.1", "3.2", "3.3", "4", "5", "6");

        // Bootstrap state still intact
        Boolean completed = jdbc.queryForObject("SELECT completed FROM bootstrap_state WHERE id = 1", Boolean.class);
        assertThat(completed).isFalse();

        jdbc.update("INSERT INTO users (email, password_hash, full_name, status) VALUES ('sec@fdr.org', '$argon2id$hash', 'Sec User', 'ACTIVE')");
        Long userId = jdbc.queryForObject("SELECT id FROM users WHERE email = 'sec@fdr.org'", Long.class);

        // MFA credential uniqueness & FK
        jdbc.update("INSERT INTO mfa_credentials (user_id, secret_ciphertext, recovery_hashes_json) VALUES (?, 'enc-secret', '[\"h1\",\"h2\"]')", userId);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO mfa_credentials (user_id, secret_ciphertext, recovery_hashes_json) VALUES (?, 'enc-secret2', '[]')", userId
        )).isInstanceOf(Exception.class);

        // Invitation & password reset token uniqueness + expiry/consumption fields
        Timestamp exp = Timestamp.from(Instant.now().plusSeconds(3600));
        jdbc.update("INSERT INTO invitation_tokens (email, role_name, token_hash, expires_at) VALUES ('inv@fdr.org', 'AUDITOR', 'hash-inv-1', ?)", exp);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO invitation_tokens (email, role_name, token_hash, expires_at) VALUES ('inv2@fdr.org', 'AUDITOR', 'hash-inv-1', ?)", exp
        )).isInstanceOf(Exception.class);

        jdbc.update("INSERT INTO password_reset_tokens (user_id, token_hash, expires_at) VALUES (?, 'hash-rst-1', ?)", userId, exp);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO password_reset_tokens (user_id, token_hash, expires_at) VALUES (?, 'hash-rst-1', ?)", userId, exp
        )).isInstanceOf(Exception.class);

        // Security & authentication events
        jdbc.update("INSERT INTO authentication_events (user_id, email, event_type, ip_address, correlation_id) VALUES (?, 'sec@fdr.org', 'LOGIN_SUCCESS', '127.0.0.1', 'corr-1')", userId);
        jdbc.update("INSERT INTO security_events (actor_user_id, event_type, severity, resource_type, resource_id, correlation_id) VALUES (?, 'BOOTSTRAP_SUPER_ADMIN_PROVISIONED', 'INFO', 'USER', '1', 'corr-1')", userId);

        // Spring Session JDBC tables + ON DELETE CASCADE
        String primaryId = UUID.randomUUID().toString();
        String sessionId = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();
        jdbc.update(
                "INSERT INTO SPRING_SESSION (PRIMARY_ID, SESSION_ID, CREATION_TIME, LAST_ACCESS_TIME, MAX_INACTIVE_INTERVAL, EXPIRY_TIME, PRINCIPAL_NAME) VALUES (?, ?, ?, ?, 1800, ?, ?)",
                primaryId, sessionId, now, now, now + 1800_000L, String.valueOf(userId)
        );
        jdbc.update(
                "INSERT INTO SPRING_SESSION_ATTRIBUTES (SESSION_PRIMARY_ID, ATTRIBUTE_NAME, ATTRIBUTE_BYTES) VALUES (?, 'SPRING_SECURITY_CONTEXT', ?)",
                primaryId, new byte[]{1, 2, 3}
        );
        jdbc.update("DELETE FROM SPRING_SESSION WHERE PRIMARY_ID = ?", primaryId);
        Integer attrCount = jdbc.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID = ?", Integer.class, primaryId);
        assertThat(attrCount).isZero();
    }

    @Test
    void v32FailureBlocksSubsequentV5AndV6Migrations() {
        DataSource ds = newH2MySqlDataSource();
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").target("3.1").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.update("INSERT INTO fdr_instruments (institution_id, fdr_ref_no, lifecycle_state) VALUES ('', 'BAD-REF', 'UNATTESTED')");

        assertThatThrownBy(() -> flyway(ds).migrate())
                .isInstanceOf(FlywayException.class)
                .hasRootCauseMessage("Reconciliation failed: fdr_instruments.id=1 has NULL or blank institution_id");

        Integer hasV5 = jdbc.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE LOWER(TABLE_NAME) = 'user_institutions'",
                Integer.class
        );
        assertThat(hasV5).isZero();
    }
}

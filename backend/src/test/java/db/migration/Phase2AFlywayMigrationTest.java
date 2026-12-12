package db.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Phase2AFlywayMigrationTest {

    private static DataSource newH2MySqlDataSource() {
        String dbName = "flyway_p2a_" + UUID.randomUUID().toString().replace("-", "");
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:" + dbName + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        ds.setUsername("sa");
        ds.setPassword("");
        return ds;
    }

    private static Flyway flywayUpTo(DataSource ds, String targetVersion) {
        return Flyway.configure()
                .dataSource(ds)
                .locations("classpath:db/migration")
                .target(targetVersion)
                .load();
    }

    @Test
    void v31CreatesBootstrapRowAndNullableInstitutionPkId() {
        DataSource ds = newH2MySqlDataSource();
        flywayUpTo(ds, "3.1").migrate();
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        Boolean completed = jdbc.queryForObject("SELECT completed FROM bootstrap_state WHERE id = 1", Boolean.class);
        assertThat(completed).isFalse();

        Integer userCount = jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class);
        assertThat(userCount).isZero();

        jdbc.update("INSERT INTO fdr_instruments (institution_id, fdr_ref_no, lifecycle_state) VALUES ('INST-X', 'REF-1', 'UNATTESTED')");
        Long pkId = jdbc.queryForObject("SELECT institution_pk_id FROM fdr_instruments WHERE fdr_ref_no = 'REF-1'", Long.class);
        assertThat(pkId).isNull();
    }

    @Test
    void v32ReconcilesValidAndTrimmedCodesAndReusesExistingInstitution() {
        DataSource ds = newH2MySqlDataSource();
        flywayUpTo(ds, "3.1").migrate();
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        jdbc.update("INSERT INTO institutions (code, name, status) VALUES ('INST-EXISTING', 'Verified Existing Bank', 'ACTIVE')");
        jdbc.update("INSERT INTO fdr_instruments (institution_id, fdr_ref_no, lifecycle_state) VALUES ('INST-EXISTING', 'REF-1', 'UNATTESTED')");
        jdbc.update("INSERT INTO fdr_instruments (institution_id, fdr_ref_no, lifecycle_state) VALUES ('  INST-TRIM  ', 'REF-2', 'UNATTESTED')");

        flywayUpTo(ds, "4").migrate();

        String existingName = jdbc.queryForObject("SELECT name FROM institutions WHERE code = 'INST-EXISTING'", String.class);
        assertThat(existingName).isEqualTo("Verified Existing Bank");

        String provisionalName = jdbc.queryForObject("SELECT name FROM institutions WHERE code = 'INST-TRIM'", String.class);
        assertThat(provisionalName).isEqualTo("PROVISIONAL - INST-TRIM");

        Integer unmapped = jdbc.queryForObject("SELECT COUNT(*) FROM fdr_instruments WHERE institution_pk_id IS NULL", Integer.class);
        assertThat(unmapped).isZero();
    }

    @Test
    void v32RejectsBlankLegacyInstitutionCodeAndRollsBack() {
        DataSource ds = newH2MySqlDataSource();
        flywayUpTo(ds, "3.1").migrate();
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        jdbc.update("INSERT INTO fdr_instruments (institution_id, fdr_ref_no, lifecycle_state) VALUES ('INST-GOOD', 'REF-1', 'UNATTESTED')");
        jdbc.update("INSERT INTO fdr_instruments (institution_id, fdr_ref_no, lifecycle_state) VALUES ('   ', 'REF-BAD', 'UNATTESTED')");

        assertThatThrownBy(() -> flywayUpTo(ds, "4").migrate())
                .isInstanceOf(FlywayException.class)
                .hasRootCauseMessage("Reconciliation failed: fdr_instruments.id=2 has NULL or blank institution_id");

        Integer instCount = jdbc.queryForObject("SELECT COUNT(*) FROM institutions", Integer.class);
        assertThat(instCount).isZero();
    }

    @Test
    void v32RejectsCaseInsensitiveCollisionsAndRollsBack() {
        DataSource ds = newH2MySqlDataSource();
        flywayUpTo(ds, "3.1").migrate();
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        jdbc.update("INSERT INTO fdr_instruments (institution_id, fdr_ref_no, lifecycle_state) VALUES ('INST-A', 'REF-1', 'UNATTESTED')");
        jdbc.update("INSERT INTO fdr_instruments (institution_id, fdr_ref_no, lifecycle_state) VALUES ('inst-a', 'REF-2', 'UNATTESTED')");

        assertThatThrownBy(() -> flywayUpTo(ds, "4").migrate())
                .isInstanceOf(FlywayException.class)
                .hasRootCauseMessage("Reconciliation failed: case-insensitive institution_id collision between 'INST-A' and 'inst-a'");

        Integer instCount = jdbc.queryForObject("SELECT COUNT(*) FROM institutions", Integer.class);
        assertThat(instCount).isZero();
    }

    @Test
    void v33EnforcesNotNullAndForeignKeyAndV4SeedsExactRbac() {
        DataSource ds = newH2MySqlDataSource();
        flywayUpTo(ds, "4").migrate();
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        // V3_3 NOT NULL & FK enforcement
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO fdr_instruments (institution_id, fdr_ref_no, lifecycle_state, institution_pk_id) VALUES ('X', 'R1', 'UNATTESTED', NULL)"
        )).isInstanceOf(Exception.class);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO fdr_instruments (institution_id, fdr_ref_no, lifecycle_state, institution_pk_id) VALUES ('X', 'R2', 'UNATTESTED', 99999)"
        )).isInstanceOf(Exception.class);

        // V4: 8 roles, 23 permissions, zero default users
        List<String> roles = jdbc.queryForList("SELECT name FROM roles ORDER BY name", String.class);
        assertThat(roles).containsExactlyInAnyOrder(
                "SUPER_ADMIN", "SECURITY_ADMIN", "INSTITUTION_ADMIN", "INSTITUTION_USER",
                "BANK_VERIFIER", "REGULATOR_REVIEWER", "REGULATOR_APPROVER", "AUDITOR"
        );

        Integer permCount = jdbc.queryForObject("SELECT COUNT(*) FROM permissions", Integer.class);
        assertThat(permCount).isEqualTo(23);

        Integer userCount = jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class);
        assertThat(userCount).isZero();

        // Duplicate prevention on roles, permissions, and institutions
        assertThatThrownBy(() -> jdbc.update("INSERT INTO roles (name, description) VALUES ('AUDITOR', 'dup')"))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO permissions (code, description) VALUES ('FDR_READ', 'dup')"))
                .isInstanceOf(Exception.class);
        jdbc.update("INSERT INTO institutions (code, name, status) VALUES ('INST-DUP', 'Dup', 'ACTIVE')");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO institutions (code, name, status) VALUES ('INST-DUP', 'Dup2', 'ACTIVE')"))
                .isInstanceOf(Exception.class);
    }
}

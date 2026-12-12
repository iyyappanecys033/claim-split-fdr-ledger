package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Reconciles legacy fdr_instruments.institution_id (VARCHAR) into institutions(id)
 * without silently merging case-colliding codes or inventing legal names.
 */
public class V3_2__ReconcileInstitutions extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection conn = context.getConnection();
        Map<Long, String> instrumentToCode = new LinkedHashMap<>();
        Map<String, String> lowerToCanonicalCode = new LinkedHashMap<>();

        try (PreparedStatement ps = conn.prepareStatement("SELECT id, institution_id FROM fdr_instruments");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long instrumentId = rs.getLong("id");
                String rawCode = rs.getString("institution_id");
                if (rawCode == null || rawCode.trim().isEmpty()) {
                    throw new IllegalStateException(
                            "Reconciliation failed: fdr_instruments.id=" + instrumentId + " has NULL or blank institution_id"
                    );
                }
                String trimmed = rawCode.trim();
                String lower = trimmed.toLowerCase(Locale.ROOT);
                String existingCanonical = lowerToCanonicalCode.get(lower);
                if (existingCanonical != null && !existingCanonical.equals(trimmed)) {
                    throw new IllegalStateException(
                            "Reconciliation failed: case-insensitive institution_id collision between '"
                                    + existingCanonical + "' and '" + trimmed + "'"
                    );
                }
                lowerToCanonicalCode.put(lower, trimmed);
                instrumentToCode.put(instrumentId, trimmed);
            }
        }

        if (instrumentToCode.isEmpty()) {
            return;
        }

        Map<String, Long> codeToPkId = new LinkedHashMap<>();
        for (String code : lowerToCanonicalCode.values()) {
            Long instId = findInstitutionIdByCode(conn, code);
            if (instId == null) {
                instId = insertProvisionalInstitution(conn, code);
            }
            codeToPkId.put(code, instId);
        }

        try (PreparedStatement updatePs = conn.prepareStatement(
                "UPDATE fdr_instruments SET institution_pk_id = ? WHERE id = ?"
        )) {
            for (Map.Entry<Long, String> entry : instrumentToCode.entrySet()) {
                Long instPkId = codeToPkId.get(entry.getValue());
                if (instPkId == null) {
                    throw new IllegalStateException(
                            "Reconciliation failed: no institution PK resolved for instrument id=" + entry.getKey()
                    );
                }
                updatePs.setLong(1, instPkId);
                updatePs.setLong(2, entry.getKey());
                updatePs.addBatch();
            }
            updatePs.executeBatch();
        }

        try (PreparedStatement checkPs = conn.prepareStatement(
                "SELECT COUNT(*) FROM fdr_instruments WHERE institution_pk_id IS NULL"
        );
             ResultSet rs = checkPs.executeQuery()) {
            if (rs.next() && rs.getLong(1) > 0) {
                throw new IllegalStateException("Reconciliation failed: unmapped fdr_instruments remain");
            }
        }
    }

    private static Long findInstitutionIdByCode(Connection conn, String code) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT id FROM institutions WHERE code = ?")) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    private static Long insertProvisionalInstitution(Connection conn, String code) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO institutions (code, name, status) VALUES (?, ?, 'PROVISIONAL')",
                PreparedStatement.RETURN_GENERATED_KEYS
        )) {
            ps.setString(1, code);
            ps.setString(2, "PROVISIONAL - " + code);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        }
        Long fallback = findInstitutionIdByCode(conn, code);
        if (fallback == null) {
            throw new IllegalStateException("Failed to insert provisional institution for code=" + code);
        }
        return fallback;
    }
}

package com.claimlens.core.engine;

import com.claimlens.core.domain.FnolRecord;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

/**
 * SHA-256 fingerprinting of claim records (Constitution Principle 2).
 *
 * <p>The fingerprint covers the canonical submitted claim fields.
 * {@code dataIssues} are derived during parsing, so they are excluded —
 * the fingerprint binds the human approval to the claim data itself.
 * Canonical form: JSON object, keys sorted, no whitespace — the same
 * canonicalization as the Python edition.
 */
public final class Fingerprints {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Fingerprints() {
    }

    public static String claimFingerprint(FnolRecord record) {
        Map<String, Object> fields = new TreeMap<>();
        fields.put("claim_id", record.claimId());
        fields.put("policy_number", record.policyNumber());
        fields.put("incident_date", record.incidentDate());
        fields.put("reported_date", record.reportedDate());
        fields.put("claim_type", record.claimType());
        fields.put("description", record.description());
        fields.put("estimated_amount", record.estimatedAmount());
        fields.put("injury_reported", record.injuryReported());
        fields.put("third_party_involved", record.thirdPartyInvolved());
        fields.put("police_report_id", record.policeReportId());
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : fields.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(quote(e.getKey())).append(':').append(render(e.getValue()));
        }
        sb.append('}');
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(sb.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String render(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String s) {
            return quote(s);
        }
        if (value instanceof Boolean b) {
            return b.toString();
        }
        if (value instanceof Double d) {
            // Match Python's json rendering of floats (2500.0, not 2500).
            return Double.toString(d);
        }
        throw new IllegalArgumentException("Unsupported fingerprint field type: " + value.getClass());
    }

    private static String quote(String s) {
        try {
            return MAPPER.writeValueAsString(s);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}

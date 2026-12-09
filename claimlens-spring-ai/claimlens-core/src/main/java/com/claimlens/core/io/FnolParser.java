package com.claimlens.core.io;

import com.claimlens.core.domain.FnolRecord;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * FNOL batch parser: batch JSON → {@link FnolRecord} list.
 *
 * <p>Malformed values never abort the parse. A bad date, a negative or
 * non-numeric amount, or a duplicate claim_id becomes a data issue on the
 * record, which the rule engine turns into a C1-class data flag. Mirrors
 * the Python edition's parser, including issue strings.
 */
public final class FnolParser {

    private FnolParser() {
    }

    public static List<FnolRecord> parseBatch(JsonNode payload) {
        JsonNode rawClaims = payload == null ? null : payload.get("claims");
        List<FnolRecord> records = new ArrayList<>();
        Map<String, Integer> seenIds = new HashMap<>();
        if (rawClaims == null || !rawClaims.isArray()) {
            return records;
        }
        int idx = 0;
        for (JsonNode raw : rawClaims) {
            if (raw == null || !raw.isObject()) {
                raw = null; // treated as an empty claim object, as in Python
            }
            List<String> issues = new ArrayList<>();
            String claimId = textOr(raw, "claim_id", "UNKNOWN-" + (idx + 1)).strip();
            if (claimId.isEmpty()) {
                claimId = "UNKNOWN-" + (idx + 1);
            }
            if (seenIds.containsKey(claimId)) {
                issues.add("duplicate claim_id '" + claimId + "' in batch (first at index "
                        + seenIds.get(claimId) + ")");
            } else {
                seenIds.put(claimId, idx);
            }
            records.add(new FnolRecord(
                    claimId,
                    textOr(raw, "policy_number", "").strip(),
                    cleanDate(raw, "incident_date", issues),
                    cleanDate(raw, "reported_date", issues),
                    textOr(raw, "claim_type", "").strip(),
                    textOr(raw, "description", ""),
                    cleanAmount(raw, issues),
                    truthy(raw, "injury_reported"),
                    truthy(raw, "third_party_involved"),
                    policeReportId(raw),
                    issues));
            idx++;
        }
        return records;
    }

    private static String cleanDate(JsonNode raw, String field, List<String> issues) {
        JsonNode node = raw == null ? null : raw.get(field);
        if (node == null || node.isNull()
                || (node.isTextual() && node.asText().isBlank())) {
            issues.add(field + " is missing");
            return null;
        }
        String text = node.isTextual() ? node.asText().strip() : node.asText().strip();
        try {
            LocalDate.parse(text);
            return text;
        } catch (DateTimeParseException e) {
            issues.add(field + " is malformed: '" + node.asText() + "'");
            return null;
        }
    }

    private static Double cleanAmount(JsonNode raw, List<String> issues) {
        JsonNode node = raw == null ? null : raw.get("estimated_amount");
        if (node == null || node.isNull()) {
            issues.add("estimated_amount is missing");
            return null;
        }
        double amount;
        if (node.isNumber()) {
            amount = node.asDouble();
        } else if (node.isTextual()) {
            try {
                amount = Double.parseDouble(node.asText().strip());
            } catch (NumberFormatException e) {
                issues.add("estimated_amount is malformed: '" + node.asText() + "'");
                return null;
            }
        } else {
            issues.add("estimated_amount is malformed: '" + node.asText() + "'");
            return null;
        }
        if (amount < 0) {
            issues.add("estimated_amount is negative: " + Double.toString(amount));
            return null;
        }
        return amount;
    }

    /** Python {@code bool(value)} semantics for JSON values. */
    private static boolean truthy(JsonNode raw, String field) {
        JsonNode node = raw == null ? null : raw.get(field);
        if (node == null || node.isNull()) {
            return false;
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        if (node.isNumber()) {
            return node.asDouble() != 0.0;
        }
        if (node.isTextual()) {
            return !node.asText().isEmpty();
        }
        return true;
    }

    private static String policeReportId(JsonNode raw) {
        JsonNode node = raw == null ? null : raw.get("police_report_id");
        if (node == null || node.isNull()) {
            return null;
        }
        String text = node.isTextual() ? node.asText().strip() : node.asText();
        return text.isEmpty() ? null : text.strip();
    }

    private static String textOr(JsonNode raw, String field, String fallback) {
        JsonNode node = raw == null ? null : raw.get(field);
        if (node == null || node.isNull()) {
            return fallback;
        }
        String text = node.isTextual() ? node.asText() : node.asText();
        return text.isEmpty() ? fallback : text;
    }
}

package com.claimlens.core.io;

import com.claimlens.core.adapter.DataPack;
import com.claimlens.core.domain.FnolRecord;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FnolParserTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private List<FnolRecord> parse(String json) throws Exception {
        return FnolParser.parseBatch(mapper.readTree(json));
    }

    @Test
    void goldenPayloadParsesFifteenRecords() throws Exception {
        var root = mapper.readTree(DataPack.goldenJson());
        List<FnolRecord> records = FnolParser.parseBatch(root);
        assertEquals(15, records.size());
        assertEquals("CLM-G01", records.get(0).claimId());
        assertEquals(2500.0, records.get(0).estimatedAmount());
    }

    @Test
    void malformedDateBecomesDataIssueNotAbort() throws Exception {
        List<FnolRecord> records = parse("{\"claims\":[{\"claim_id\":\"X1\",\"policy_number\":\"POL-1001\","
                + "\"incident_date\":\"not-a-date\",\"reported_date\":\"2026-09-10\",\"claim_type\":\"auto\","
                + "\"estimated_amount\":2000}]}");
        assertEquals(1, records.size());
        assertNull(records.get(0).incidentDate());
        assertTrue(records.get(0).dataIssues().stream()
                .anyMatch(i -> i.contains("incident_date is malformed")), records.get(0).dataIssues().toString());
    }

    @Test
    void negativeAmountBecomesDataIssue() throws Exception {
        List<FnolRecord> records = parse("{\"claims\":[{\"claim_id\":\"X2\",\"policy_number\":\"POL-1001\","
                + "\"incident_date\":\"2026-09-10\",\"reported_date\":\"2026-09-10\",\"claim_type\":\"auto\","
                + "\"estimated_amount\":-5}]}");
        assertNull(records.get(0).estimatedAmount());
        assertTrue(records.get(0).dataIssues().stream()
                .anyMatch(i -> i.contains("estimated_amount is negative: -5.0")), records.get(0).dataIssues().toString());
    }

    @Test
    void missingFieldsBecomeDataIssues() throws Exception {
        List<FnolRecord> records = parse("{\"claims\":[{\"claim_id\":\"X3\"}]}");
        FnolRecord r = records.get(0);
        assertTrue(r.dataIssues().contains("incident_date is missing"));
        assertTrue(r.dataIssues().contains("reported_date is missing"));
        assertTrue(r.dataIssues().contains("estimated_amount is missing"));
    }

    @Test
    void duplicateClaimIdIsFlaggedNotMerged() throws Exception {
        List<FnolRecord> records = parse("{\"claims\":["
                + "{\"claim_id\":\"DUP\",\"policy_number\":\"POL-1001\",\"incident_date\":\"2026-09-10\",\"reported_date\":\"2026-09-10\",\"estimated_amount\":100},"
                + "{\"claim_id\":\"DUP\",\"policy_number\":\"POL-1001\",\"incident_date\":\"2026-09-10\",\"reported_date\":\"2026-09-10\",\"estimated_amount\":100}]}");
        assertEquals(2, records.size());
        assertTrue(records.get(0).dataIssues().isEmpty());
        assertTrue(records.get(1).dataIssues().stream()
                .anyMatch(i -> i.contains("duplicate claim_id 'DUP' in batch (first at index 0)")));
    }

    @Test
    void emptyBatchParsesToEmptyList() throws Exception {
        assertTrue(parse("{\"claims\":[]}").isEmpty());
        assertTrue(parse("{}").isEmpty());
    }
}

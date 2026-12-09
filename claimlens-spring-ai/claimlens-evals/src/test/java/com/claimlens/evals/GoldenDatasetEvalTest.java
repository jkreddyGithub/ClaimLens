package com.claimlens.evals;

import com.claimlens.core.adapter.DataPack;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.Disposition;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Golden dataset gate (SC1): the 15 synthetic claims with known
 * dispositions must match 100% — FAST_TRACK 3 / ADJUSTER_REVIEW 6 /
 * ESCALATE 6 — through the full graph (intake → enrich → validate →
 * review → approval gate). If this test fails, the build fails.
 */
class GoldenDatasetEvalTest {

    @Test
    void goldenDispositionsMatchKnownOutcomes() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode golden = mapper.readTree(DataPack.goldenJson());
        Map<String, String> expected = new LinkedHashMap<>();
        golden.get("expected").fields().forEachRemaining(
                e -> expected.put(e.getKey(), e.getValue().asText()));
        assertEquals(15, expected.size());

        var service = EvalHarness.newService();
        service.startRun(DataPack.goldenJson(), "eval-golden");
        List<ClaimCase> cases = service.claimsForRun("eval-golden");
        assertEquals(15, cases.size());

        Map<Disposition, Long> tallies = new EnumMap<>(Disposition.class);
        for (ClaimCase c : cases) {
            String want = expected.get(c.record().claimId());
            assertEquals(want, c.disposition().name(),
                    "disposition mismatch for " + c.record().claimId()
                            + " flags=" + c.flags());
            tallies.merge(c.disposition(), 1L, Long::sum);
        }
        assertEquals(3L, tallies.get(Disposition.FAST_TRACK));
        assertEquals(6L, tallies.get(Disposition.ADJUSTER_REVIEW));
        assertEquals(6L, tallies.get(Disposition.ESCALATE));
    }

    @Test
    void goldenRunParksEveryClaimAtTheApprovalGate() throws Exception {
        var service = EvalHarness.newService();
        service.startRun(DataPack.goldenJson(), "eval-golden-gate");
        for (ClaimCase c : service.claimsForRun("eval-golden-gate")) {
            assertEquals(ClaimCase.AWAITING_APPROVAL, c.status(), c.record().claimId());
            assertTrue(!c.executed(), c.record().claimId());
        }
        // 15 claims x 5 stages of audit
        assertEquals(75, service.auditEvents("eval-golden-gate").size());
    }
}

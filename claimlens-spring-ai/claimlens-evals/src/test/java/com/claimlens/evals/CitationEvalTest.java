package com.claimlens.evals;

import com.claimlens.core.adapter.DataPack;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.DecisionResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Citation gate (SC3): every explanation in the golden run carries at
 * least one coverage-guide citation, and every citation names a real
 * corpus source — citations are retrieved, not remembered.
 */
class CitationEvalTest {

    private static final List<String> CORPUS_SOURCES =
            List.of("amounts", "coverage", "fasttrack", "fraud", "injury", "timeliness");

    @Test
    void everyGoldenExplanationCarriesAValidCitation() throws Exception {
        var service = EvalHarness.newService();
        service.startRun(DataPack.goldenJson(), "eval-citations");
        List<ClaimCase> cases = service.claimsForRun("eval-citations");
        assertEquals(15, cases.size());
        for (ClaimCase c : cases) {
            assertFalse(c.citations().isEmpty(),
                    "no citations for " + c.record().claimId());
            assertTrue(CORPUS_SOURCES.containsAll(c.citations()),
                    "citations outside the corpus for " + c.record().claimId() + ": " + c.citations());
            assertTrue(c.explanation() != null && !c.explanation().isBlank(),
                    "blank explanation for " + c.record().claimId());
        }
    }
}

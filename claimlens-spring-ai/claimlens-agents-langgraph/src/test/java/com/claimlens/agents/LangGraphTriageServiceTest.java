package com.claimlens.agents;

import com.claimlens.core.adapter.DataPack;
import com.claimlens.core.adapter.DeterministicExplainer;
import com.claimlens.core.adapter.InMemoryAuditLog;
import com.claimlens.core.adapter.InMemoryCaseStore;
import com.claimlens.core.adapter.SimulatorExecutor;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.DecisionResult;
import com.claimlens.core.domain.Disposition;
import com.claimlens.core.domain.Passage;
import com.claimlens.core.engine.RuleEngine;
import com.claimlens.core.port.RagPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LangGraphTriageServiceTest {

    /** Canned RAG for graph tests: the pipeline shape is what is under test here. */
    private static final RagPort CANNED_RAG = (query, k) -> List.of(
            new Passage("coverage", "Coverage Guide — Coverage Basics (C1)", "guide text", 0.5));

    private static LangGraphTriageService newService() throws Exception {
        TriageDeps deps = new TriageDeps(
                new InMemoryCaseStore(),
                new InMemoryAuditLog(),
                new RuleEngine(DataPack.ruleConfig()),
                DataPack.policyStore(),
                DataPack.claimHistory(),
                CANNED_RAG,
                new DeterministicExplainer(),
                new SimulatorExecutor());
        return new LangGraphTriageService(new TriageGraphFactory(deps), deps);
    }

    @Test
    void sampleMixedRunProducesExpectedTalliesAndAudit() throws Exception {
        LangGraphTriageService service = newService();
        String runId = service.startRun(DataPack.sampleJson("sample_mixed.json"), "test-mixed");
        List<ClaimCase> cases = service.claimsForRun(runId);
        assertEquals(5, cases.size());
        Map<Disposition, Long> tallies = cases.stream()
                .collect(Collectors.groupingBy(ClaimCase::disposition, Collectors.counting()));
        assertEquals(1L, tallies.get(Disposition.FAST_TRACK));
        assertEquals(3L, tallies.get(Disposition.ADJUSTER_REVIEW));
        assertEquals(1L, tallies.get(Disposition.ESCALATE));
        assertEquals(4, cases.stream().filter(c -> !c.flags().isEmpty()).count());
        assertEquals(1, cases.stream().filter(ClaimCase::partial).count());
        assertTrue(cases.stream().allMatch(c -> ClaimCase.AWAITING_APPROVAL.equals(c.status())));
        assertTrue(cases.stream().allMatch(c -> !c.citations().isEmpty()));
        // 5 claims x 5 stages (intake, enrich, validate, review, approval_gate)
        assertEquals(25, service.auditEvents(runId).size());
    }

    @Test
    void approveExecutesOnceAndRejectNeverExecutes() throws Exception {
        LangGraphTriageService service = newService();
        String runId = service.startRun(DataPack.sampleJson("sample_mixed.json"), "test-decide");

        DecisionResult first = service.decide("CLM-S9", "APPROVE");
        assertTrue(first.ok(), first.reason());
        assertEquals(ClaimCase.EXECUTED, service.getClaim("CLM-S9").status());
        assertEquals(1, service.getClaim("CLM-S9").executionCount());

        DecisionResult second = service.decide("CLM-S9", "APPROVE");
        assertFalse(second.ok());
        assertEquals(1, service.getClaim("CLM-S9").executionCount());

        DecisionResult rejected = service.decide("CLM-S5", "REJECT");
        assertTrue(rejected.ok(), rejected.reason());
        assertEquals(ClaimCase.REJECTED, service.getClaim("CLM-S5").status());
        assertFalse(service.getClaim("CLM-S5").executed());

        // 25 run events + approval(2) + reject(2); the refused second approval adds none
        assertEquals(29, service.auditEvents(runId).size());
    }

    @Test
    void goldenSpotChecksThroughTheGraph() throws Exception {
        LangGraphTriageService service = newService();
        service.startRun(DataPack.goldenJson(), "test-golden");
        assertEquals(Disposition.FAST_TRACK, service.getClaim("CLM-G01").disposition());
        assertEquals(Disposition.ESCALATE, service.getClaim("CLM-G04").disposition());
        assertEquals(Disposition.ADJUSTER_REVIEW, service.getClaim("CLM-G12").disposition());
        assertEquals(Disposition.ESCALATE, service.getClaim("CLM-G13").disposition());
        assertTrue(service.getClaim("CLM-G06").partial());
    }

    @Test
    void mermaidDiagramNamesTheNodes() throws Exception {
        LangGraphTriageService service = newService();
        String mermaid = service.mermaid();
        assertTrue(mermaid.contains("intake"), mermaid);
        assertTrue(mermaid.contains("approval_gate"), mermaid);
        assertTrue(mermaid.contains("action"), mermaid);
    }

    @Test
    void unknownClaimDecisionIsRefused() throws Exception {
        LangGraphTriageService service = newService();
        DecisionResult result = service.decide("CLM-NOPE", "APPROVE");
        assertFalse(result.ok());
        assertTrue(result.reason().contains("unknown claim"), result.reason());
    }
}

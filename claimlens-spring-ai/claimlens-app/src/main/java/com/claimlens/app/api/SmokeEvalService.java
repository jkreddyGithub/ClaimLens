package com.claimlens.app.api;

import com.claimlens.agents.LangGraphTriageService;
import com.claimlens.agents.TriageDeps;
import com.claimlens.agents.TriageGraphFactory;
import com.claimlens.core.adapter.DataPack;
import com.claimlens.core.adapter.DeterministicExplainer;
import com.claimlens.core.adapter.InMemoryAuditLog;
import com.claimlens.core.adapter.InMemoryCaseStore;
import com.claimlens.core.adapter.SimulatorExecutor;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.engine.RuleEngine;
import com.claimlens.core.port.RagPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The eval-gate smoke check behind {@code GET /api/evals/smoke}: runs the
 * golden dataset through an isolated, locally wired triage service (real
 * graph, real rules, real RAG; deterministic explainer) and reports the
 * golden match and citation coverage — the same compact gate as the
 * Python edition's {@code run_smoke}.
 */
@Service
public class SmokeEvalService {

    private final RagPort rag;
    private Map<String, Object> cache;

    public SmokeEvalService(RagPort rag) {
        this.rag = rag;
    }

    public synchronized Map<String, Object> runSmoke() {
        if (cache != null) {
            return cache;
        }
        try {
            TriageDeps deps = new TriageDeps(
                    new InMemoryCaseStore(),
                    new InMemoryAuditLog(),
                    new RuleEngine(DataPack.ruleConfig()),
                    DataPack.policyStore(),
                    DataPack.claimHistory(),
                    rag,
                    new DeterministicExplainer(),
                    new SimulatorExecutor());
            LangGraphTriageService service =
                    new LangGraphTriageService(new TriageGraphFactory(deps), deps);
            ObjectMapper mapper = new ObjectMapper();
            JsonNode golden = mapper.readTree(DataPack.goldenJson());
            Map<String, String> expected = new LinkedHashMap<>();
            golden.get("expected").fields().forEachRemaining(
                    e -> expected.put(e.getKey(), e.getValue().asText()));

            service.startRun(DataPack.goldenJson(), "eval-golden");
            List<ClaimCase> cases = service.claimsForRun("eval-golden");
            int matched = 0;
            List<String> missingCitations = new ArrayList<>();
            for (ClaimCase c : cases) {
                if (c.disposition() != null
                        && c.disposition().name().equals(expected.get(c.record().claimId()))) {
                    matched++;
                }
                if (c.citations().isEmpty()) {
                    missingCitations.add(c.record().claimId());
                }
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("golden", matched + "/" + expected.size());
            result.put("citations_checked", cases.size());
            result.put("citations_missing", missingCitations);
            result.put("passed", matched == expected.size() && missingCitations.isEmpty());
            cache = result;
            return result;
        } catch (Exception e) {
            throw new IllegalStateException("Eval smoke failed", e);
        }
    }
}

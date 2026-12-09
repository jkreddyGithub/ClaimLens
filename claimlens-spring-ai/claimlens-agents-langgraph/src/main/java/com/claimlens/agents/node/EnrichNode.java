package com.claimlens.agents.node;

import com.claimlens.agents.TriageDeps;
import com.claimlens.agents.TriageState;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.Enrichment;
import com.claimlens.core.domain.Policy;
import org.bsc.langgraph4j.action.NodeAction;

import java.util.List;
import java.util.Map;

/**
 * Enrich: join each claim to the policy store and claim history through the
 * ports (the same data the MCP/@Tool boundary serves). An unknown policy
 * marks the claim partial — data is never invented.
 */
public final class EnrichNode extends NodeSupport implements NodeAction<TriageState> {

    public EnrichNode(TriageDeps deps) {
        super(deps);
    }

    @Override
    public Map<String, Object> apply(TriageState state) {
        for (String claimId : state.claimIds()) {
            ClaimCase claimCase = mustGet(claimId);
            Policy policy = deps.policyStore().getPolicy(claimCase.record().policyNumber());
            var history = deps.history().historyFor(claimCase.record().policyNumber());
            claimCase.setEnrichment(new Enrichment(
                    policy != null,
                    policy,
                    history,
                    policy == null ? List.of("policy") : List.of()));
            claimCase.setPartial(policy == null);
            claimCase.setStatus(ClaimCase.ENRICHED);
            deps.caseStore().save(claimCase);
            deps.audit().append(claimCase.runId(), claimId, "enrich",
                    policy != null ? "policy found" : "policy NOT found — partial");
        }
        return Map.of();
    }
}

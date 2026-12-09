package com.claimlens.agents.node;

import com.claimlens.agents.TriageDeps;
import com.claimlens.agents.TriageState;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.RuleFlag;
import org.bsc.langgraph4j.action.NodeAction;

import java.util.Map;
import java.util.stream.Collectors;

/** Validate: run the deterministic C1–C5 engine over each enriched claim. Flags only. */
public final class ValidateNode extends NodeSupport implements NodeAction<TriageState> {

    public ValidateNode(TriageDeps deps) {
        super(deps);
    }

    @Override
    public Map<String, Object> apply(TriageState state) {
        for (String claimId : state.claimIds()) {
            ClaimCase claimCase = mustGet(claimId);
            if (claimCase.enrichment() == null) {
                throw new IllegalStateException("claim " + claimId + " was not enriched");
            }
            claimCase.setFlags(deps.engine().evaluate(claimCase.record(), claimCase.enrichment()));
            claimCase.setStatus(ClaimCase.VALIDATED);
            deps.caseStore().save(claimCase);
            String summary = claimCase.flags().isEmpty()
                    ? "no flags"
                    : claimCase.flags().stream().map(f -> f.code().name())
                            .collect(Collectors.joining(", "));
            deps.audit().append(claimCase.runId(), claimId, "validate", summary);
        }
        return Map.of();
    }
}

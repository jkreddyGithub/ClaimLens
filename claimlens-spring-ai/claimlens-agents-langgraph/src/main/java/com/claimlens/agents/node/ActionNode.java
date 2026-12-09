package com.claimlens.agents.node;

import com.claimlens.agents.TriageDeps;
import com.claimlens.agents.TriageState;
import com.claimlens.core.domain.ClaimCase;
import org.bsc.langgraph4j.action.NodeAction;

import java.util.Map;

/**
 * Action: the re-entry point for a human decision. On REJECT the claim is
 * marked REJECTED and never executes. On APPROVE the gated simulator
 * executor runs — it re-checks status and fingerprint itself, so there is
 * no path around the gate.
 */
public final class ActionNode extends NodeSupport implements NodeAction<TriageState> {

    public ActionNode(TriageDeps deps) {
        super(deps);
    }

    @Override
    public Map<String, Object> apply(TriageState state) {
        String claimId = state.decidedClaimId();
        if (claimId == null || claimId.isBlank()) {
            return Map.of();
        }
        ClaimCase claimCase = mustGet(claimId);
        if (TriageState.REJECT.equals(state.decision())) {
            if (!ClaimCase.EXECUTED.equals(claimCase.status())) {
                claimCase.setStatus(ClaimCase.REJECTED);
                deps.caseStore().save(claimCase);
            }
            deps.audit().append(claimCase.runId(), claimId, "action", "rejected — never executes");
            return Map.of();
        }
        boolean executed = deps.executor().execute(claimCase);
        deps.caseStore().save(claimCase);
        deps.audit().append(claimCase.runId(), claimId, "action",
                executed ? "executed (simulator)"
                        : "execution refused; status " + claimCase.status());
        return Map.of();
    }
}

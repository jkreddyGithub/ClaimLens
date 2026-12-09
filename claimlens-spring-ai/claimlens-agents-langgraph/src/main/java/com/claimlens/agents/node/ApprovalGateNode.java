package com.claimlens.agents.node;

import com.claimlens.agents.TriageDeps;
import com.claimlens.agents.TriageState;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.Disposition;
import com.claimlens.core.domain.ProposedAction;
import com.claimlens.core.engine.Fingerprints;
import org.bsc.langgraph4j.action.NodeAction;

import java.util.Map;

/**
 * Approval gate: propose the simulator action for each reviewed claim and
 * bind it to the SHA-256 fingerprint of the exact record reviewed, then
 * park the claim as AWAITING_APPROVAL. Nothing executes in this node — a
 * human decision re-enters the graph at the action node.
 */
public final class ApprovalGateNode extends NodeSupport implements NodeAction<TriageState> {

    public ApprovalGateNode(TriageDeps deps) {
        super(deps);
    }

    @Override
    public Map<String, Object> apply(TriageState state) {
        for (String claimId : state.claimIds()) {
            ClaimCase claimCase = mustGet(claimId);
            String fingerprint = Fingerprints.claimFingerprint(claimCase.record());
            String kind = claimCase.disposition() == Disposition.FAST_TRACK
                    ? ProposedAction.SIMULATOR_PAYMENT
                    : ProposedAction.SIMULATOR_RESERVE;
            claimCase.setProposedAction(new ProposedAction(
                    kind,
                    claimCase.record().estimatedAmount() == null
                            ? 0.0 : claimCase.record().estimatedAmount(),
                    fingerprint));
            claimCase.setStatus(ClaimCase.AWAITING_APPROVAL);
            deps.caseStore().save(claimCase);
            deps.audit().append(claimCase.runId(), claimId, "approval_gate",
                    "proposed " + kind + " bound to fingerprint " + fingerprint.substring(0, 12) + "…");
        }
        return Map.of();
    }
}

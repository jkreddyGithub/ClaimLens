package com.claimlens.core.adapter;

import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.engine.Fingerprints;
import com.claimlens.core.port.ActionExecutorPort;

/**
 * Simulator-only payment/reserve execution behind the human gate. The
 * executor is the ONLY mutating action in the system: it refuses unless the
 * case is APPROVED, the approval fingerprint still matches the record (a
 * changed record voids the approval), and the case has not already executed
 * (idempotent).
 */
public final class SimulatorExecutor implements ActionExecutorPort {

    @Override
    public boolean execute(ClaimCase claimCase) {
        if (claimCase.executed()) {
            return false; // idempotent: a second execution is refused
        }
        if (!ClaimCase.APPROVED.equals(claimCase.status())) {
            return false; // no execution without a human approval
        }
        if (claimCase.approvedFingerprint() == null) {
            return false;
        }
        if (!Fingerprints.claimFingerprint(claimCase.record()).equals(claimCase.approvedFingerprint())) {
            return false; // record changed after approval -> approval void
        }
        claimCase.setExecuted(true);
        claimCase.setExecutionCount(claimCase.executionCount() + 1);
        claimCase.setStatus(ClaimCase.EXECUTED);
        return true;
    }
}

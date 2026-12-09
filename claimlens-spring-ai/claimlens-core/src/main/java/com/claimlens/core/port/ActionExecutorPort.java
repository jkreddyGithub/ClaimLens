package com.claimlens.core.port;

import com.claimlens.core.domain.ClaimCase;

/**
 * Executes the proposed simulator action for an approved case. Must refuse
 * unless the case is APPROVED and the approval fingerprint still matches the
 * record; must be idempotent (a second execution is refused).
 */
public interface ActionExecutorPort {
    boolean execute(ClaimCase claimCase);
}

package com.claimlens.core.port;

import com.claimlens.core.domain.AuditEvent;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.DecisionResult;

import java.util.List;

/**
 * The triage workflow as seen by the API layer: start a run over an FNOL
 * batch, read cases and audit events, and record human decisions.
 * Implementations run the agent graph; approval re-enters the same graph.
 */
public interface TriagePipeline {

    /** Start a run from a batch JSON body ({@code {"claims":[...]}}); returns the run id. */
    String startRun(String payloadJson);

    /** Record a human decision: {@code "APPROVE"} or {@code "REJECT"}. */
    DecisionResult decide(String claimId, String decision);

    ClaimCase getClaim(String claimId);

    List<ClaimCase> claimsForRun(String runId);

    List<AuditEvent> auditEvents(String runId);

    /** The workflow graph as a Mermaid diagram. */
    String mermaid();
}

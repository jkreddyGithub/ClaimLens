package com.claimlens.agents;

import com.claimlens.core.domain.AuditEvent;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.DecisionResult;
import com.claimlens.core.engine.Fingerprints;
import com.claimlens.core.port.TriagePipeline;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.RunnableConfig;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * {@link TriagePipeline} on the LangGraph4j graph. A run executes the full
 * graph once; a human decision re-enters the same graph with the single
 * decided claim so execution always flows through the action node — there
 * is no side door around the graph.
 *
 * <p>The approval gate binds the human's decision to the SHA-256
 * fingerprint of the exact record reviewed: if the record changed since
 * review, approval is refused (void). Mirrors the Python edition's
 * TriageService decision-for-decision.
 */
public final class LangGraphTriageService implements TriagePipeline {

    private final CompiledGraph<TriageState> graph;
    private final TriageDeps deps;
    private final String mermaid;

    public LangGraphTriageService(TriageGraphFactory factory, TriageDeps deps) throws Exception {
        this.graph = factory.compile();
        this.deps = deps;
        this.mermaid = factory.mermaidDiagram();
    }

    @Override
    public String startRun(String payloadJson) {
        String runId = "run-" + UUID.randomUUID().toString().substring(0, 12);
        invoke(Map.of(
                TriageState.RUN_ID, runId,
                TriageState.PAYLOAD_JSON, payloadJson == null ? "{}" : payloadJson,
                TriageState.CLAIM_IDS, List.of(),
                TriageState.DECISION, ""), runId);
        return runId;
    }

    /** Start a run with a caller-chosen id (used by evals for stable run names). */
    public String startRun(String payloadJson, String runId) {
        invoke(Map.of(
                TriageState.RUN_ID, runId,
                TriageState.PAYLOAD_JSON, payloadJson == null ? "{}" : payloadJson,
                TriageState.CLAIM_IDS, List.of(),
                TriageState.DECISION, ""), runId);
        return runId;
    }

    @Override
    public DecisionResult decide(String claimId, String decision) {
        ClaimCase claimCase = deps.caseStore().get(claimId);
        if (claimCase == null) {
            return DecisionResult.refused("unknown claim " + claimId);
        }
        if (ClaimCase.EXECUTED.equals(claimCase.status())) {
            return DecisionResult.refused("claim already executed");
        }
        if (!ClaimCase.AWAITING_APPROVAL.equals(claimCase.status())
                || claimCase.proposedAction() == null) {
            return DecisionResult.refused(
                    "claim is " + claimCase.status() + ", not awaiting approval");
        }
        if (TriageState.APPROVE.equals(decision)) {
            String currentFp = Fingerprints.claimFingerprint(claimCase.record());
            if (!currentFp.equals(claimCase.proposedAction().fingerprint())) {
                deps.audit().append(claimCase.runId(), claimId, "approval",
                        "REFUSED: record changed since review — approval void (proposed "
                                + claimCase.proposedAction().fingerprint().substring(0, 12)
                                + "…, current " + currentFp.substring(0, 12) + "…)");
                return DecisionResult.refused("record changed since review; approval void");
            }
            claimCase.setApprovedFingerprint(currentFp);
            claimCase.setStatus(ClaimCase.APPROVED);
            deps.caseStore().save(claimCase);
            deps.audit().append(claimCase.runId(), claimId, "approval",
                    "approved by human; fingerprint " + currentFp.substring(0, 12) + "…");
        } else if (TriageState.REJECT.equals(decision)) {
            deps.audit().append(claimCase.runId(), claimId, "approval", "rejected by human");
        } else {
            return DecisionResult.refused("unknown decision '" + decision + "'");
        }
        invoke(Map.of(
                TriageState.RUN_ID, claimCase.runId(),
                TriageState.PAYLOAD_JSON, "",
                TriageState.CLAIM_IDS, List.of(claimId),
                TriageState.DECIDED_CLAIM_ID, claimId,
                TriageState.DECISION, decision), claimCase.runId() + "-" + claimId);
        ClaimCase updated = deps.caseStore().get(claimId);
        return DecisionResult.ok(updated.status());
    }

    @Override
    public ClaimCase getClaim(String claimId) {
        return deps.caseStore().get(claimId);
    }

    @Override
    public List<ClaimCase> claimsForRun(String runId) {
        return deps.caseStore().byRun(runId);
    }

    @Override
    public List<AuditEvent> auditEvents(String runId) {
        return deps.audit().events(runId);
    }

    @Override
    public String mermaid() {
        return mermaid;
    }

    private void invoke(Map<String, Object> args, String threadId) {
        try {
            graph.invoke(GraphInput.args(args), RunnableConfig.builder().threadId(threadId).build());
        } catch (Exception e) {
            throw new IllegalStateException("Graph invocation failed for thread " + threadId, e);
        }
    }
}

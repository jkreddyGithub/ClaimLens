package com.claimlens.core.domain;

import java.util.List;

/**
 * The mutable per-claim aggregate held by the case store (the system of
 * record). Graph state carries only ids; this record carries data.
 *
 * <p>Status lifecycle: RECEIVED → ENRICHED → VALIDATED → REVIEWED →
 * AWAITING_APPROVAL → APPROVED → EXECUTED, or → REJECTED.
 */
public final class ClaimCase {

    public static final String RECEIVED = "RECEIVED";
    public static final String ENRICHED = "ENRICHED";
    public static final String VALIDATED = "VALIDATED";
    public static final String REVIEWED = "REVIEWED";
    public static final String AWAITING_APPROVAL = "AWAITING_APPROVAL";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String EXECUTED = "EXECUTED";

    private final String runId;
    private FnolRecord record;
    private Enrichment enrichment;
    private List<RuleFlag> flags = List.of();
    private Disposition disposition;
    private String explanation;
    private List<String> citations = List.of();
    private boolean partial;
    private String status = RECEIVED;
    private ProposedAction proposedAction;
    private String approvedFingerprint;
    private boolean executed;
    private int executionCount;

    public ClaimCase(String runId, FnolRecord record) {
        this.runId = runId;
        this.record = record;
    }

    public String runId() {
        return runId;
    }

    public FnolRecord record() {
        return record;
    }

    public void setRecord(FnolRecord record) {
        this.record = record;
    }

    public Enrichment enrichment() {
        return enrichment;
    }

    public void setEnrichment(Enrichment enrichment) {
        this.enrichment = enrichment;
    }

    public List<RuleFlag> flags() {
        return flags;
    }

    public void setFlags(List<RuleFlag> flags) {
        this.flags = flags == null ? List.of() : List.copyOf(flags);
    }

    public Disposition disposition() {
        return disposition;
    }

    public void setDisposition(Disposition disposition) {
        this.disposition = disposition;
    }

    public String explanation() {
        return explanation;
    }

    public void setExplanation(String explanation) {
        this.explanation = explanation;
    }

    public List<String> citations() {
        return citations;
    }

    public void setCitations(List<String> citations) {
        this.citations = citations == null ? List.of() : List.copyOf(citations);
    }

    public boolean partial() {
        return partial;
    }

    public void setPartial(boolean partial) {
        this.partial = partial;
    }

    public String status() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public ProposedAction proposedAction() {
        return proposedAction;
    }

    public void setProposedAction(ProposedAction proposedAction) {
        this.proposedAction = proposedAction;
    }

    public String approvedFingerprint() {
        return approvedFingerprint;
    }

    public void setApprovedFingerprint(String approvedFingerprint) {
        this.approvedFingerprint = approvedFingerprint;
    }

    public boolean executed() {
        return executed;
    }

    public void setExecuted(boolean executed) {
        this.executed = executed;
    }

    public int executionCount() {
        return executionCount;
    }

    public void setExecutionCount(int executionCount) {
        this.executionCount = executionCount;
    }
}

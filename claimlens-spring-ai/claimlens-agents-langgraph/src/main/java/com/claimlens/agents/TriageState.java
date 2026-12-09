package com.claimlens.agents;

import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;

import java.util.List;
import java.util.Map;

/**
 * Graph state for the triage workflow. Mirrors the Python edition: the case
 * store is the system of record, so state carries the run id, the raw batch
 * payload (on a fresh run), the claim ids, and — on an approval re-entry —
 * the decided claim id and the human decision. Nothing else.
 */
public class TriageState extends AgentState {

    public static final String RUN_ID = "runId";
    public static final String PAYLOAD_JSON = "payloadJson";
    public static final String CLAIM_IDS = "claimIds";
    public static final String DECIDED_CLAIM_ID = "decidedClaimId";
    public static final String DECISION = "decision";

    public static final String APPROVE = "APPROVE";
    public static final String REJECT = "REJECT";

    public static Map<String, Channel<?>> channels() {
        return Map.of(
                RUN_ID, Channels.base(() -> ""),
                PAYLOAD_JSON, Channels.base(() -> ""),
                CLAIM_IDS, Channels.base(() -> List.of()),
                DECIDED_CLAIM_ID, Channels.base(() -> ""),
                DECISION, Channels.base(() -> ""));
    }

    public TriageState(Map<String, Object> initData) {
        super(initData);
    }

    public String runId() {
        return this.<String>value(RUN_ID).orElse("");
    }

    public String payloadJson() {
        return this.<String>value(PAYLOAD_JSON).orElse("");
    }

    @SuppressWarnings("unchecked")
    public List<String> claimIds() {
        return this.<List<String>>value(CLAIM_IDS).orElse(List.of());
    }

    public String decidedClaimId() {
        return this.<String>value(DECIDED_CLAIM_ID).orElse("");
    }

    public String decision() {
        return this.<String>value(DECISION).orElse("");
    }
}

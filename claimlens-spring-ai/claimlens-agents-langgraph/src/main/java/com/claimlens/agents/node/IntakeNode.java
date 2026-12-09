package com.claimlens.agents.node;

import com.claimlens.agents.TriageDeps;
import com.claimlens.agents.TriageState;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.FnolRecord;
import com.claimlens.core.io.FnolParser;
import org.bsc.langgraph4j.action.NodeAction;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Intake: parse the FNOL batch into one case per claim and persist them.
 * Malformed values were normalized by the parser into data issues; they are
 * named in the audit detail, never silently corrected.
 */
public final class IntakeNode extends NodeSupport implements NodeAction<TriageState> {

    public IntakeNode(TriageDeps deps) {
        super(deps);
    }

    @Override
    public Map<String, Object> apply(TriageState state) {
        String runId = state.runId();
        List<FnolRecord> records = FnolParser.parseBatch(readTree(state.payloadJson()));
        List<String> claimIds = new ArrayList<>();
        for (FnolRecord record : records) {
            ClaimCase claimCase = new ClaimCase(runId, record);
            deps.caseStore().save(claimCase);
            claimIds.add(record.claimId());
            String detail = "case created";
            if (!record.dataIssues().isEmpty()) {
                detail += "; data issues: " + String.join("; ", record.dataIssues());
            }
            deps.audit().append(runId, record.claimId(), "intake", detail);
        }
        return Map.of(TriageState.CLAIM_IDS, claimIds);
    }
}

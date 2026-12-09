package com.claimlens.agents.node;

import com.claimlens.agents.TriageDeps;
import com.claimlens.agents.TriageState;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.CoverageCode;
import com.claimlens.core.domain.Explanation;
import com.claimlens.core.domain.Passage;
import com.claimlens.core.engine.DispositionDecider;
import org.bsc.langgraph4j.action.NodeAction;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Review: compute the disposition (deterministic decider — before any model
 * call), retrieve coverage-guide passages for the claim's flag families,
 * and have the explainer explain the decided routing with citations to
 * those passages only.
 */
public final class ReviewNode extends NodeSupport implements NodeAction<TriageState> {

    private static final Map<CoverageCode, String> CODE_QUERIES = Map.of(
            CoverageCode.C1, "coverage active policy period not found",
            CoverageCode.C2, "late reporting timeliness thirty days",
            CoverageCode.C3, "injury claim specialist handling escalation",
            CoverageCode.C4, "estimate deductible limit amount routing",
            CoverageCode.C5, "fraud indicators duplicate claim theft police report threshold");
    private static final String CLEAN_QUERY = "fast-track criteria active policy timely no injury";

    public ReviewNode(TriageDeps deps) {
        super(deps);
    }

    @Override
    public Map<String, Object> apply(TriageState state) {
        for (String claimId : state.claimIds()) {
            ClaimCase claimCase = mustGet(claimId);
            claimCase.setDisposition(DispositionDecider.decide(claimCase.flags()));
            var queries = new TreeSet<String>();
            if (claimCase.flags().isEmpty()) {
                queries.add(CLEAN_QUERY);
            } else {
                for (var flag : claimCase.flags()) {
                    queries.add(CODE_QUERIES.get(flag.code()));
                }
            }
            Map<String, Passage> bySource = new LinkedHashMap<>();
            for (String query : queries) {
                for (Passage passage : deps.rag().retrieve(query, 2)) {
                    bySource.putIfAbsent(passage.sourceId(), passage);
                }
            }
            List<Passage> passages = new ArrayList<>(bySource.values());
            Explanation explanation = deps.explainer().explain(
                    claimCase.record(), claimCase.flags(), passages);
            claimCase.setExplanation(explanation.text());
            claimCase.setCitations(explanation.citations());
            claimCase.setStatus(ClaimCase.REVIEWED);
            deps.caseStore().save(claimCase);
            deps.audit().append(claimCase.runId(), claimId, "review",
                    "disposition " + claimCase.disposition() + "; citations " + claimCase.citations());
        }
        return Map.of();
    }
}

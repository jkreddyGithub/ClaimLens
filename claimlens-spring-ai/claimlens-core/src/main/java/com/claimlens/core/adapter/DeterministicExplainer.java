package com.claimlens.core.adapter;

import com.claimlens.core.domain.Explanation;
import com.claimlens.core.domain.FnolRecord;
import com.claimlens.core.domain.Passage;
import com.claimlens.core.domain.RuleFlag;
import com.claimlens.core.port.ExplainerPort;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Deterministic offline explainer: composes the explanation from the flags
 * and the retrieved passages. Same input → same output. This is the core
 * fallback used whenever a provider model is unavailable or fails, and the
 * semantic twin of the Python edition's stub explainer.
 */
public final class DeterministicExplainer implements ExplainerPort {

    @Override
    public Explanation explain(FnolRecord record, List<RuleFlag> flags, List<Passage> passages) {
        List<String> citations = passages.stream().map(Passage::sourceId).toList();
        String body;
        if (flags == null || flags.isEmpty()) {
            body = "No coverage flags were raised: the policy is active, the "
                    + "incident is inside the policy period, the claim was "
                    + "reported on time, no injury is reported, the estimate is "
                    + "above the deductible and within the limit, and no fraud "
                    + "indicators are present.";
        } else {
            String parts = flags.stream()
                    .map(f -> f.code() + " " + f.kind().value() + " — " + f.detail())
                    .collect(Collectors.joining("; "));
            body = "Flags raised: " + parts + ".";
        }
        String guide = "";
        if (passages != null && !passages.isEmpty()) {
            Passage first = passages.get(0);
            guide = " Per the coverage guide [" + first.sourceId() + "] (" + first.title()
                    + "): this routing follows the guide's handling for this situation.";
        }
        String text = "Claim " + record.claimId() + " (" + record.claimType() + ") on policy "
                + record.policyNumber() + ": " + body + guide;
        return new Explanation(text, citations);
    }
}

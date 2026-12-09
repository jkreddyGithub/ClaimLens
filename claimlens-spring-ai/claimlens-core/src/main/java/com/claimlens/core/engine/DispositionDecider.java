package com.claimlens.core.engine;

import com.claimlens.core.domain.CoverageCode;
import com.claimlens.core.domain.Disposition;
import com.claimlens.core.domain.RuleFlag;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Disposition decider — pure, deterministic, per claim (never a batch
 * average; Constitution Principle 1).
 *
 * <pre>
 *   no flags              -&gt; FAST_TRACK
 *   any C1 or C3 flag     -&gt; ESCALATE
 *   any C2 / C4 / C5 flag -&gt; ADJUSTER_REVIEW
 * </pre>
 */
public final class DispositionDecider {

    private DispositionDecider() {
    }

    public static Disposition decide(List<RuleFlag> flags) {
        Set<CoverageCode> codes = flags.stream().map(RuleFlag::code).collect(Collectors.toSet());
        if (codes.isEmpty()) {
            return Disposition.FAST_TRACK;
        }
        if (codes.contains(CoverageCode.C1) || codes.contains(CoverageCode.C3)) {
            return Disposition.ESCALATE;
        }
        return Disposition.ADJUSTER_REVIEW;
    }
}

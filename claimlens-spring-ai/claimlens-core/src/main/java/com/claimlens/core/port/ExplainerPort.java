package com.claimlens.core.port;

import com.claimlens.core.domain.Explanation;
import com.claimlens.core.domain.FnolRecord;
import com.claimlens.core.domain.Passage;
import com.claimlens.core.domain.RuleFlag;

import java.util.List;

/**
 * The model boundary. Implementations receive the already-computed flags and
 * the retrieved passages; the return type ({@link Explanation}) has no
 * disposition field, so a model can never decide (Constitution Principle 1).
 */
public interface ExplainerPort {
    Explanation explain(FnolRecord record, List<RuleFlag> flags, List<Passage> passages);
}

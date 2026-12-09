package com.claimlens.core.domain;

import java.util.List;

/**
 * Explainer output. NOTE: deliberately NO disposition field — the model can
 * never carry or change a decision (Constitution Principle 1). Citations are
 * coverage-guide source ids, restricted to passages actually retrieved.
 */
public record Explanation(String text, List<String> citations) {

    public Explanation {
        citations = citations == null ? List.of() : List.copyOf(citations);
    }
}

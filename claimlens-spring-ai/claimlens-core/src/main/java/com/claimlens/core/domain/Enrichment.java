package com.claimlens.core.domain;

import java.util.List;

/**
 * The enrichment join result for one claim. When the policy is not found,
 * {@code policy} is null and {@code missing} names the missing reference —
 * the claim is partial; data is never invented.
 */
public record Enrichment(
        boolean policyFound,
        Policy policy,
        List<HistoryEntry> history,
        List<String> missing) {

    public Enrichment {
        history = history == null ? List.of() : List.copyOf(history);
        missing = missing == null ? List.of() : List.copyOf(missing);
    }
}

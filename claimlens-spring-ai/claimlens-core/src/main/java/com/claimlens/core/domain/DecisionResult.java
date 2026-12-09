package com.claimlens.core.domain;

/** Outcome of a human approve/reject decision on a claim. */
public record DecisionResult(boolean ok, String status, String reason) {

    public static DecisionResult ok(String status) {
        return new DecisionResult(true, status, null);
    }

    public static DecisionResult refused(String reason) {
        return new DecisionResult(false, null, reason);
    }
}

package com.claimlens.core.domain;

import java.util.List;

/** Read model returned by the API for one claim. */
public record ClaimView(
        String claimId,
        String policyNumber,
        String claimType,
        boolean partial,
        List<RuleFlag> flags,
        Disposition disposition,
        String explanation,
        List<String> citations,
        String status,
        boolean executed) {

    public static ClaimView from(ClaimCase c) {
        return new ClaimView(
                c.record().claimId(),
                c.record().policyNumber(),
                c.record().claimType(),
                c.partial(),
                c.flags(),
                c.disposition(),
                c.explanation(),
                c.citations(),
                c.status(),
                c.executed());
    }
}

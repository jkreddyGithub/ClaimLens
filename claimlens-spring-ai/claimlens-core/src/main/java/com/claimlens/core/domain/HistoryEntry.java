package com.claimlens.core.domain;

/** One prior claim in the (synthetic) claim-history store. */
public record HistoryEntry(
        String claimId,
        String policyNumber,
        String incidentDate,
        String claimType,
        String status) {
}

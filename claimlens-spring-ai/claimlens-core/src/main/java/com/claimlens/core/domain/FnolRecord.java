package com.claimlens.core.domain;

import java.util.List;

/**
 * One parsed FNOL claim. Malformed source values are normalized to null and
 * recorded in {@code dataIssues} (they become C1 data flags in the engine —
 * never a parse abort).
 */
public record FnolRecord(
        String claimId,
        String policyNumber,
        String incidentDate,
        String reportedDate,
        String claimType,
        String description,
        Double estimatedAmount,
        boolean injuryReported,
        boolean thirdPartyInvolved,
        String policeReportId,
        List<String> dataIssues) {

    public FnolRecord {
        dataIssues = dataIssues == null ? List.of() : List.copyOf(dataIssues);
    }

    /** Copy with a different estimate — used by tests that mutate a record after review. */
    public FnolRecord withEstimatedAmount(Double amount) {
        return new FnolRecord(claimId, policyNumber, incidentDate, reportedDate, claimType,
                description, amount, injuryReported, thirdPartyInvolved, policeReportId, dataIssues);
    }
}

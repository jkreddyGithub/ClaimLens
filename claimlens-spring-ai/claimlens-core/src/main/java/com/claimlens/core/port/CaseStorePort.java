package com.claimlens.core.port;

import com.claimlens.core.domain.ClaimCase;

import java.util.List;

/** The system of record for claim cases. */
public interface CaseStorePort {
    void save(ClaimCase claimCase);

    ClaimCase get(String claimId);

    List<ClaimCase> byRun(String runId);
}

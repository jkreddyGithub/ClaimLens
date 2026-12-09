package com.claimlens.core.adapter;

import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.port.CaseStorePort;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** In-memory {@link CaseStorePort} — the system of record for claim cases. */
public final class InMemoryCaseStore implements CaseStorePort {

    private final Map<String, ClaimCase> cases = new LinkedHashMap<>();

    @Override
    public synchronized void save(ClaimCase claimCase) {
        cases.put(claimCase.record().claimId(), claimCase);
    }

    @Override
    public synchronized ClaimCase get(String claimId) {
        return cases.get(claimId);
    }

    @Override
    public synchronized List<ClaimCase> byRun(String runId) {
        return cases.values().stream().filter(c -> c.runId().equals(runId)).toList();
    }
}

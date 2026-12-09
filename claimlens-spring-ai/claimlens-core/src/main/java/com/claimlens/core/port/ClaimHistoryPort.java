package com.claimlens.core.port;

import com.claimlens.core.domain.HistoryEntry;

import java.util.List;

/** Read-only claim-history store, keyed by policy number. */
public interface ClaimHistoryPort {
    List<HistoryEntry> historyFor(String policyNumber);
}

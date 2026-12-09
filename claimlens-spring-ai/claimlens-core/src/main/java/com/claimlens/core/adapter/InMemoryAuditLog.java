package com.claimlens.core.adapter;

import com.claimlens.core.domain.AuditEvent;
import com.claimlens.core.port.AuditPort;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Append-only in-memory {@link AuditPort} (Constitution Principle 5).
 * Events are never mutated or removed; the log is a regulatory artifact.
 */
public final class InMemoryAuditLog implements AuditPort {

    private final List<AuditEvent> events = new ArrayList<>();
    private long seq = 0;

    @Override
    public synchronized void append(String runId, String claimId, String stage, String detail) {
        seq += 1;
        events.add(new AuditEvent(seq, runId, claimId, stage, detail, Instant.now().toString()));
    }

    @Override
    public synchronized List<AuditEvent> events(String runId) {
        return events.stream().filter(e -> e.runId().equals(runId)).toList();
    }

    @Override
    public synchronized List<AuditEvent> allEvents() {
        return List.copyOf(events);
    }
}

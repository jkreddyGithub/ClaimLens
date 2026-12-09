package com.claimlens.core.port;

import com.claimlens.core.domain.AuditEvent;

import java.util.List;

/** Append-only audit log (Constitution Principle 5). Events are never mutated or removed. */
public interface AuditPort {
    void append(String runId, String claimId, String stage, String detail);

    List<AuditEvent> events(String runId);

    List<AuditEvent> allEvents();
}

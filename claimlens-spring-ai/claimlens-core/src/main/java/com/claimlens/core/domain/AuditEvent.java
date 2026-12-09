package com.claimlens.core.domain;

/** One append-only audit event. {@code at} is an ISO-8601 UTC timestamp. */
public record AuditEvent(long seq, String runId, String claimId, String stage, String detail, String at) {
}

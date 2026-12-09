package com.claimlens.core.domain;

/** One deterministic rule finding. Flags only — a flag never decides wording and never executes. */
public record RuleFlag(CoverageCode code, FlagKind kind, String detail) {
}

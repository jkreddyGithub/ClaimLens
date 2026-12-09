package com.claimlens.core.domain;

/** Per-claim routing disposition, computed deterministically by the decider. */
public enum Disposition {
    FAST_TRACK,
    ADJUSTER_REVIEW,
    ESCALATE
}

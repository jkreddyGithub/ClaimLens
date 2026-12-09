package com.claimlens.core.domain;

/** The specific kind of a {@link RuleFlag}; {@code value} is the stable wire form. */
public enum FlagKind {
    POLICY_INACTIVE("policy_inactive"),
    POLICY_NOT_FOUND("policy_not_found"),
    OUTSIDE_PERIOD("outside_period"),
    DATA_INVALID("data_invalid"),
    LATE_REPORT("late_report"),
    INJURY("injury"),
    BELOW_DEDUCTIBLE("below_deductible"),
    EXCEEDS_LIMIT("exceeds_limit"),
    DUPLICATE_CLAIM("duplicate_claim"),
    THEFT_NO_POLICE_REPORT("theft_no_police_report"),
    NEAR_THRESHOLD("near_threshold");

    private final String value;

    FlagKind(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}

package com.claimlens.core.domain;

/** A policy from the (synthetic) policy store. Dates are ISO strings, as submitted. */
public record Policy(
        String policyNumber,
        String status,
        String periodStart,
        String periodEnd,
        double deductible,
        double limit,
        String holderName) {
}

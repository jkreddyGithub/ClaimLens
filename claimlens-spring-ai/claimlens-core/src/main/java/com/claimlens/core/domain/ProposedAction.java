package com.claimlens.core.domain;

/**
 * The action proposed at the approval gate. {@code fingerprint} is the
 * SHA-256 of the claim record at proposal time; approval binds to it.
 */
public record ProposedAction(String kind, double amount, String fingerprint) {
    public static final String SIMULATOR_PAYMENT = "simulator_payment";
    public static final String SIMULATOR_RESERVE = "simulator_reserve";
}

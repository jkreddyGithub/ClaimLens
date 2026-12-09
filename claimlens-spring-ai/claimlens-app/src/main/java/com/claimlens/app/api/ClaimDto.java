package com.claimlens.app.api;

import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.RuleFlag;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Wire shape of one claim — field names mirror the Python edition's API
 * (snake_case) so the two editions can be compared response for response.
 */
public record ClaimDto(
        @JsonProperty("claim_id") String claimId,
        @JsonProperty("policy_number") String policyNumber,
        @JsonProperty("claim_type") String claimType,
        boolean partial,
        List<FlagDto> flags,
        String disposition,
        String explanation,
        List<String> citations,
        String status,
        boolean executed) {

    public record FlagDto(String code, String kind, String detail) {
        static FlagDto from(RuleFlag f) {
            return new FlagDto(f.code().name(), f.kind().value(), f.detail());
        }
    }

    public static ClaimDto from(ClaimCase c) {
        return new ClaimDto(
                c.record().claimId(),
                c.record().policyNumber(),
                c.record().claimType(),
                c.partial(),
                c.flags().stream().map(FlagDto::from).toList(),
                c.disposition() == null ? null : c.disposition().name(),
                c.explanation(),
                c.citations(),
                c.status(),
                c.executed());
    }
}

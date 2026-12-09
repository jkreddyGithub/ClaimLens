package com.claimlens.app.api;

import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.DecisionResult;
import com.claimlens.core.port.TriagePipeline;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * Claims: read one claim; record the human decision at the approval gate.
 * A refused decision (already executed, not awaiting approval, or a record
 * changed since review) is a 409 — never a silent no-op.
 */
@RestController
@RequestMapping("/api/claims")
@Tag(name = "Claims", description = "Claim views and the fingerprint-bound human approval gate")
public class ClaimController {

    private final TriagePipeline pipeline;

    public ClaimController(TriagePipeline pipeline) {
        this.pipeline = pipeline;
    }

    public record DecisionResponse(@JsonProperty("claim_id") String claimId, String status) {
    }

    @GetMapping("/{claimId}")
    @Operation(summary = "One claim view")
    public ClaimDto one(@PathVariable("claimId") String claimId) {
        ClaimCase claimCase = pipeline.getClaim(claimId);
        if (claimCase == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown claim " + claimId);
        }
        return ClaimDto.from(claimCase);
    }

    @PostMapping("/{claimId}/approve")
    @Operation(summary = "Approve the proposed action (fingerprint-checked)")
    public ResponseEntity<?> approve(@PathVariable("claimId") String claimId) {
        return decide(claimId, "APPROVE");
    }

    @PostMapping("/{claimId}/reject")
    @Operation(summary = "Reject the proposed action — the claim never executes")
    public ResponseEntity<?> reject(@PathVariable("claimId") String claimId) {
        return decide(claimId, "REJECT");
    }

    private ResponseEntity<?> decide(String claimId, String decision) {
        if (pipeline.getClaim(claimId) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown claim " + claimId);
        }
        DecisionResult result = pipeline.decide(claimId, decision);
        if (!result.ok()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("detail", result.reason()));
        }
        return ResponseEntity.ok(new DecisionResponse(claimId, result.status()));
    }
}

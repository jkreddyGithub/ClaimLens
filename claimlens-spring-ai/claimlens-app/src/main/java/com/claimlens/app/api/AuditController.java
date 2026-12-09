package com.claimlens.app.api;

import com.claimlens.core.domain.AuditEvent;
import com.claimlens.core.port.TriagePipeline;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The append-only audit trail, per run (Constitution Principle 5). */
@RestController
@RequestMapping("/api/audit")
@Tag(name = "Audit", description = "Append-only audit trail")
public class AuditController {

    private final TriagePipeline pipeline;

    public AuditController(TriagePipeline pipeline) {
        this.pipeline = pipeline;
    }

    public record AuditResponse(@JsonProperty("run_id") String runId, List<AuditEvent> events) {
    }

    @GetMapping("/{runId}")
    @Operation(summary = "Audit events for a run, in sequence order")
    public AuditResponse audit(@PathVariable("runId") String runId) {
        return new AuditResponse(runId, pipeline.auditEvents(runId));
    }
}

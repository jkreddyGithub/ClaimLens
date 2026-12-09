package com.claimlens.app.api;

import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.port.TriagePipeline;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Runs: start a triage run from an FNOL batch, or from the bundled sample batch. */
@RestController
@RequestMapping("/api/runs")
@Tag(name = "Runs", description = "Run the triage graph over an FNOL batch")
public class RunController {

    private final TriagePipeline pipeline;

    public RunController(TriagePipeline pipeline) {
        this.pipeline = pipeline;
    }

    public record RunStarted(@JsonProperty("run_id") String runId) {
    }

    public record SampleStarted(@JsonProperty("run_id") String runId, Map<String, Integer> tallies) {
    }

    public record RunClaims(@JsonProperty("run_id") String runId, Map<String, Integer> tallies,
                            List<ClaimDto> claims) {
    }

    @PostMapping
    @Operation(summary = "Start a run from an FNOL batch JSON body ({\"claims\":[...]})")
    public ResponseEntity<RunStarted> start(@RequestBody String payloadJson) {
        String runId = pipeline.startRun(payloadJson);
        return ResponseEntity.status(HttpStatus.CREATED).body(new RunStarted(runId));
    }

    @PostMapping("/sample")
    @Operation(summary = "Start a run from the bundled sample batch (5 mixed claims)")
    public ResponseEntity<SampleStarted> sample() {
        String payload = com.claimlens.core.adapter.DataPack.sampleJson("sample_mixed.json");
        String runId = pipeline.startRun(payload);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new SampleStarted(runId, tallies(pipeline.claimsForRun(runId))));
    }

    @GetMapping("/{runId}/claims")
    @Operation(summary = "Claim views for a run, with disposition tallies")
    public RunClaims claims(@PathVariable("runId") String runId) {
        List<ClaimCase> cases = pipeline.claimsForRun(runId);
        if (cases.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown run " + runId);
        }
        return new RunClaims(runId, tallies(cases),
                cases.stream().map(ClaimDto::from).toList());
    }

    /** Tallies in the Python edition's shape: per-disposition counts + flagged + partial. */
    static Map<String, Integer> tallies(List<ClaimCase> cases) {
        Map<String, Integer> tallies = new LinkedHashMap<>();
        tallies.put("FAST_TRACK", 0);
        tallies.put("ADJUSTER_REVIEW", 0);
        tallies.put("ESCALATE", 0);
        tallies.put("flagged", 0);
        tallies.put("partial", 0);
        for (ClaimCase c : cases) {
            if (c.disposition() != null) {
                tallies.merge(c.disposition().name(), 1, Integer::sum);
            }
            if (!c.flags().isEmpty()) {
                tallies.merge("flagged", 1, Integer::sum);
            }
            if (c.partial()) {
                tallies.merge("partial", 1, Integer::sum);
            }
        }
        return tallies;
    }
}

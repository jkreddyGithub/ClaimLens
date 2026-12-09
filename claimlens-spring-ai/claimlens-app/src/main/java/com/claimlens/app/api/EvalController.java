package com.claimlens.app.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Eval smoke: golden + citation gate result on an isolated service (cached after first run). */
@RestController
@RequestMapping("/api/evals")
@Tag(name = "Evals", description = "Evaluation gate status")
public class EvalController {

    private final SmokeEvalService smokeEvalService;

    public EvalController(SmokeEvalService smokeEvalService) {
        this.smokeEvalService = smokeEvalService;
    }

    @GetMapping("/smoke")
    @Operation(summary = "Smoke eval result (golden dispositions + citations)")
    public Map<String, Object> smoke() {
        return smokeEvalService.runSmoke();
    }
}

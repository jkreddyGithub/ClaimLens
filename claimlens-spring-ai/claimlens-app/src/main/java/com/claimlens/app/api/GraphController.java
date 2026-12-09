package com.claimlens.app.api;

import com.claimlens.core.port.TriagePipeline;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The workflow graph as a Mermaid diagram, generated from the live graph definition. */
@RestController
@RequestMapping("/api/graph")
@Tag(name = "Graph", description = "The agent graph (Mermaid)")
public class GraphController {

    private final TriagePipeline pipeline;

    public GraphController(TriagePipeline pipeline) {
        this.pipeline = pipeline;
    }

    @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
    @Operation(summary = "Mermaid diagram of the triage graph")
    public String graph() {
        return pipeline.mermaid();
    }

    @GetMapping(value = "/mermaid", produces = MediaType.TEXT_PLAIN_VALUE)
    @Operation(summary = "Mermaid diagram of the triage graph (explicit path)")
    public String mermaid() {
        return pipeline.mermaid();
    }
}

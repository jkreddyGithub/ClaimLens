package com.claimlens.app.api;

import com.claimlens.core.port.AgentRuntimePort;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Liveness + active wiring, mirroring the Python edition's /health shape.
 * Also reports the AgentCore assist channel's availability — inert and
 * honestly unavailable until CLAIMLENS_AGENTCORE_ARN is set.
 */
@RestController
@Tag(name = "Health", description = "Liveness and wiring")
public class HealthController {

    private final AgentRuntimePort agentRuntime;
    private final String provider;

    public HealthController(AgentRuntimePort agentRuntime,
                            @Value("${claimlens.ai.provider:stub}") String provider) {
        this.agentRuntime = agentRuntime;
        this.provider = provider;
    }

    @GetMapping("/health")
    @Operation(summary = "Liveness, tool wiring, and explainer provider")
    public Map<String, Object> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "ok");
        body.put("tools", "spring-ai");
        body.put("provider", provider);
        body.put("agentcore_available", agentRuntime.available());
        return body;
    }
}

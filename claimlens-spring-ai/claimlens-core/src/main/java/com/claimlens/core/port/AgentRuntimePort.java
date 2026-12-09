package com.claimlens.core.port;

import com.claimlens.core.domain.AgentRuntimeResult;

/**
 * Optional AWS Bedrock AgentCore assist channel. The local deterministic
 * pipeline never depends on it; when no runtime ARN is configured the
 * adapter is inert and reports not-invoked (honest unavailability).
 */
public interface AgentRuntimePort {
    boolean available();

    AgentRuntimeResult invoke(String promptJson);
}

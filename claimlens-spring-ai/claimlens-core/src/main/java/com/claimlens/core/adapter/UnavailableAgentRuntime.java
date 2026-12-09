package com.claimlens.core.adapter;

import com.claimlens.core.domain.AgentRuntimeResult;
import com.claimlens.core.port.AgentRuntimePort;

/**
 * Honest placeholder for the AgentCore assist channel when no runtime ARN
 * is configured: reports unavailable, never simulates an invocation.
 */
public final class UnavailableAgentRuntime implements AgentRuntimePort {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public AgentRuntimeResult invoke(String promptJson) {
        return AgentRuntimeResult.notInvoked("No AgentCore runtime ARN configured");
    }
}

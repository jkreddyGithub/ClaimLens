package com.claimlens.core.domain;

/** Result of an optional AgentCore runtime invocation (assist channel only). */
public record AgentRuntimeResult(boolean invoked, String detail) {

    public static AgentRuntimeResult notInvoked(String detail) {
        return new AgentRuntimeResult(false, detail);
    }
}

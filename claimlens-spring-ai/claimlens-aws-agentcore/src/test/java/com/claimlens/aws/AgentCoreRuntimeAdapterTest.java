package com.claimlens.aws;

import com.claimlens.core.domain.AgentRuntimeResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentCoreRuntimeAdapterTest {

    @Test
    void noArnMeansUnavailableAndNotInvoked() {
        AgentCoreRuntimeAdapter adapter = new AgentCoreRuntimeAdapter("", "us-east-1");
        assertFalse(adapter.available());
        AgentRuntimeResult result = adapter.invoke("{}");
        assertFalse(result.invoked());
        assertTrue(result.detail().contains("No AgentCore runtime ARN"), result.detail());
    }

    @Test
    void nullArnIsTreatedAsUnconfigured() {
        AgentCoreRuntimeAdapter adapter = new AgentCoreRuntimeAdapter(null, null);
        assertFalse(adapter.available());
    }

    @Test
    void configuredArnReportsAvailableWithoutInvoking() {
        AgentCoreRuntimeAdapter adapter = new AgentCoreRuntimeAdapter(
                "arn:aws:bedrock-agentcore:us-east-1:123456789012:runtime/example", "us-east-1");
        assertTrue(adapter.available());
    }
}

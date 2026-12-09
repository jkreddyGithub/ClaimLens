package com.claimlens.aws;

import com.claimlens.core.domain.AgentRuntimeResult;
import com.claimlens.core.port.AgentRuntimePort;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockagentcore.BedrockAgentCoreClient;
import software.amazon.awssdk.services.bedrockagentcore.model.InvokeAgentRuntimeResponse;

import java.util.UUID;

/**
 * {@link AgentRuntimePort} over the AWS SDK for Java v2 Bedrock AgentCore
 * client ({@code InvokeAgentRuntime}). This is an optional assist channel:
 * with no runtime ARN configured the adapter is inert and reports
 * not-invoked, and the local deterministic pipeline never depends on it.
 *
 * <p>The AWS client is built lazily on first invoke — never at
 * construction — so merely having this adapter on the classpath or in a
 * Spring context costs nothing and touches no credentials.
 */
public final class AgentCoreRuntimeAdapter implements AgentRuntimePort {

    private static final int MAX_DETAIL_CHARS = 2000;
    private static final String DEFAULT_REGION = "us-east-1";

    private final String runtimeArn;
    private final String region;

    private volatile BedrockAgentCoreClient client;

    public AgentCoreRuntimeAdapter(String runtimeArn, String region) {
        this.runtimeArn = runtimeArn == null ? "" : runtimeArn.trim();
        this.region = (region == null || region.isBlank()) ? DEFAULT_REGION : region.trim();
    }

    /** Build from environment: {@code CLAIMLENS_AGENTCORE_ARN} and {@code AWS_REGION}. */
    public static AgentCoreRuntimeAdapter fromEnv() {
        String arn = System.getenv("CLAIMLENS_AGENTCORE_ARN");
        String region = System.getenv("AWS_REGION");
        if (region == null || region.isBlank()) {
            region = System.getenv("AWS_DEFAULT_REGION");
        }
        return new AgentCoreRuntimeAdapter(arn, region);
    }

    @Override
    public boolean available() {
        return !runtimeArn.isBlank();
    }

    @Override
    public AgentRuntimeResult invoke(String promptJson) {
        if (!available()) {
            return AgentRuntimeResult.notInvoked("No AgentCore runtime ARN configured");
        }
        try {
            // AgentCore requires runtime session ids of at least 33 characters.
            String sessionId = "claimlens-" + UUID.randomUUID();
            ResponseBytes<InvokeAgentRuntimeResponse> response = client().invokeAgentRuntimeAsBytes(b -> b
                    .agentRuntimeArn(runtimeArn)
                    .runtimeSessionId(sessionId)
                    .payload(SdkBytes.fromUtf8String(promptJson == null ? "" : promptJson)));
            String body = response.asUtf8String();
            if (body != null && body.length() > MAX_DETAIL_CHARS) {
                body = body.substring(0, MAX_DETAIL_CHARS);
            }
            return new AgentRuntimeResult(true, body);
        } catch (Exception ex) {
            return AgentRuntimeResult.notInvoked("AgentCore invoke failed: " + ex.getMessage());
        }
    }

    private BedrockAgentCoreClient client() {
        BedrockAgentCoreClient local = client;
        if (local == null) {
            synchronized (this) {
                local = client;
                if (local == null) {
                    local = BedrockAgentCoreClient.builder()
                            .region(Region.of(region))
                            .credentialsProvider(DefaultCredentialsProvider.create())
                            .build();
                    client = local;
                }
            }
        }
        return local;
    }
}

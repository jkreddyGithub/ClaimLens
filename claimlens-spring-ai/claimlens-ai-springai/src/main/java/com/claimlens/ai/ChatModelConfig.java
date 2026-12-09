package com.claimlens.ai;

import com.claimlens.core.port.ClaimHistoryPort;
import com.claimlens.core.port.ExplainerPort;
import com.claimlens.core.port.PolicyStorePort;
import com.claimlens.core.port.RagPort;
import org.springframework.ai.bedrock.converse.BedrockChatOptions;
import org.springframework.ai.bedrock.converse.BedrockProxyChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;

import java.util.ArrayList;
import java.util.List;

/**
 * Provider wiring for the Spring AI adapter. One {@link ChatModel} bean is
 * selected by {@code claimlens.ai.provider}:
 *
 * <ul>
 *   <li>{@code stub} (default) — {@link StubChatModel}, deterministic and
 *       fully offline; no network calls at startup or at runtime.</li>
 *   <li>{@code ollama} — Spring AI {@code OllamaChatModel} against a local
 *       Ollama server.</li>
 *   <li>{@code bedrock} — Spring AI Bedrock Converse model
 *       ({@code BedrockProxyChatModel} in Spring AI 1.1.x) using the default
 *       AWS credentials provider chain.</li>
 * </ul>
 *
 * The {@link ChatClient} bean carries the cross-cutting concerns as
 * defaults: {@link SimpleLoggerAdvisor} for observability,
 * {@link GuardrailAdvisor} as the output guardrail, and the
 * {@link ClaimTools} tool beans when their backing ports are present.
 * Swapping providers never touches the core or the adapter. The Spring AI
 * MCP client is on the classpath via
 * {@code spring-ai-starter-mcp-client}; it stays disabled unless an MCP
 * server is configured (see application.yml).
 */
@Configuration
public class ChatModelConfig {

    @Bean
    @ConditionalOnMissingBean(ChatModel.class)
    public ChatModel chatModel(
            @Value("${claimlens.ai.provider:stub}") String provider,
            @Value("${claimlens.ai.ollama.base-url:http://localhost:11434}") String ollamaBaseUrl,
            @Value("${claimlens.ai.ollama.model:llama3.1}") String ollamaModel,
            @Value("${claimlens.ai.bedrock.region:us-east-1}") String bedrockRegion,
            @Value("${claimlens.ai.bedrock.model:us.anthropic.claude-sonnet-4-20250514-v1:0}") String bedrockModel) {
        return switch (provider == null ? "stub" : provider.trim().toLowerCase()) {
            case "ollama" -> OllamaChatModel.builder()
                    .ollamaApi(OllamaApi.builder().baseUrl(ollamaBaseUrl).build())
                    .defaultOptions(OllamaChatOptions.builder().model(ollamaModel).build())
                    .toolCallingManager(ToolCallingManager.builder().build())
                    .build();
            case "bedrock" -> BedrockProxyChatModel.builder()
                    .region(Region.of(bedrockRegion))
                    .credentialsProvider(DefaultCredentialsProvider.create())
                    .defaultOptions(BedrockChatOptions.builder().model(bedrockModel).build())
                    .toolCallingManager(ToolCallingManager.builder().build())
                    .build();
            default -> new StubChatModel();
        };
    }

    @Bean
    @ConditionalOnBean({PolicyStorePort.class, ClaimHistoryPort.class, RagPort.class})
    @ConditionalOnMissingBean(ClaimTools.class)
    public ClaimTools claimTools(PolicyStorePort policyStore, ClaimHistoryPort history, RagPort rag) {
        return new ClaimTools(policyStore, history, rag);
    }

    @Bean
    @ConditionalOnMissingBean(ChatClient.class)
    public ChatClient chatClient(ChatModel chatModel, ObjectProvider<ClaimTools> claimTools) {
        ChatClient.Builder builder = ChatClient.builder(chatModel)
                .defaultAdvisors(new SimpleLoggerAdvisor(), new GuardrailAdvisor());
        List<Object> tools = new ArrayList<>();
        claimTools.ifAvailable(tools::add);
        if (!tools.isEmpty()) {
            builder.defaultTools(tools.toArray());
        }
        return builder.build();
    }

    @Bean
    @ConditionalOnMissingBean(ExplainerPort.class)
    public ExplainerPort explainerPort(ChatClient chatClient,
                                       @Value("${claimlens.ai.provider:stub}") String provider,
                                       @Value("${claimlens.ai.ollama.model:llama3.1}") String ollamaModel,
                                       @Value("${claimlens.ai.bedrock.model:us.anthropic.claude-sonnet-4-20250514-v1:0}") String bedrockModel) {
        String modelId = switch (provider == null ? "stub" : provider.trim().toLowerCase()) {
            case "ollama" -> "ollama:" + ollamaModel;
            case "bedrock" -> "bedrock:" + bedrockModel;
            default -> "stub";
        };
        return new SpringAiExplainerAdapter(chatClient, modelId);
    }
}

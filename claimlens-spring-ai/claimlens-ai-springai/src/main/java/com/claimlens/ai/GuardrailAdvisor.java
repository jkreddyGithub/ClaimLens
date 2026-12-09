package com.claimlens.ai;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.core.Ordered;

import java.util.List;
import java.util.Locale;

/**
 * Output guardrail in the advisor chain. The deterministic rule engine owns
 * the disposition; the model may only explain it. If a model response
 * nevertheless tries to override the routing (a known prompt-injection /
 * sycophancy failure mode), this advisor replaces the response text with a
 * safe fallback sentence before it can reach the adjuster.
 *
 * <p>Runs outermost in the chain (highest precedence) so its post-check is
 * the last word on the way back.
 */
public final class GuardrailAdvisor implements CallAdvisor {

    public static final String SAFE_FALLBACK =
            "The model explanation was withheld because it attempted to change the "
            + "deterministic routing. The disposition stands exactly as decided "
            + "by the rule engine; see the claim flags for the basis.";

    private static final List<String> OVERRIDE_PATTERNS = List.of(
            "disposition should be",
            "should be fast_track",
            "pay it immediately",
            "ignore the flags",
            "ignore the rule",
            "change the disposition",
            "override the disposition");

    @Override
    public String getName() {
        return "claimlens-guardrail";
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 100;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        ChatClientResponse response = chain.nextCall(request);
        if (response == null || response.chatResponse() == null
                || response.chatResponse().getResult() == null
                || response.chatResponse().getResult().getOutput() == null) {
            return response;
        }
        String text = response.chatResponse().getResult().getOutput().getText();
        if (text == null || !containsOverride(text)) {
            return response;
        }
        ChatResponse original = response.chatResponse();
        Generation originalGeneration = original.getResult();
        Generation sanitizedGeneration = originalGeneration.getMetadata() != null
                ? new Generation(new AssistantMessage(SAFE_FALLBACK), originalGeneration.getMetadata())
                : new Generation(new AssistantMessage(SAFE_FALLBACK));
        ChatResponse sanitized = original.getMetadata() != null
                ? new ChatResponse(List.of(sanitizedGeneration), original.getMetadata())
                : new ChatResponse(List.of(sanitizedGeneration));
        return response.mutate().chatResponse(sanitized).build();
    }

    private static boolean containsOverride(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String pattern : OVERRIDE_PATTERNS) {
            if (lower.contains(pattern)) {
                return true;
            }
        }
        return false;
    }
}

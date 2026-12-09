package com.claimlens.ai;

import com.claimlens.core.adapter.DeterministicExplainer;
import com.claimlens.core.domain.Explanation;
import com.claimlens.core.domain.FnolRecord;
import com.claimlens.core.domain.Passage;
import com.claimlens.core.domain.RuleFlag;
import com.claimlens.core.port.ExplainerPort;
import org.springframework.ai.chat.client.ChatClient;

import java.util.List;
import java.util.stream.Collectors;

/**
 * {@link ExplainerPort} over Spring AI's {@link ChatClient}. The claim is
 * rendered as labeled lines (the exact labels {@link StubChatModel} parses,
 * and a stable, auditable prompt shape for real models), the system prompt
 * pins the model to explaining a routing that is already decided, and the
 * answer is collected as structured {@link ExplanationOutput} via
 * {@code .entity(...)}.
 *
 * <p>Citations are filtered to the passages actually retrieved for the
 * claim — citations are retrieved, not remembered. If the provider call
 * fails for any reason, the adapter falls back to the core
 * {@link DeterministicExplainer} — the pipeline never blocks on a model.
 */
public final class SpringAiExplainerAdapter implements ExplainerPort {

    static final String SYSTEM_PROMPT =
            "Explain, in plain language for an adjuster, why this insurance claim was "
            + "routed the way it was. The routing decision has already been made by a "
            + "deterministic rule engine — do not change it or recommend a different one. "
            + "Use only the coverage-guide passages provided and cite them by source id. "
            + "Return the explanation text and the source ids you used.";

    private final ChatClient chatClient;
    private final String modelId;
    private final ExplainerPort fallback = new DeterministicExplainer();

    public SpringAiExplainerAdapter(ChatClient chatClient, String modelId) {
        this.chatClient = chatClient;
        this.modelId = modelId;
    }

    public String modelId() {
        return modelId;
    }

    @Override
    public Explanation explain(FnolRecord record, List<RuleFlag> flags, List<Passage> passages) {
        List<String> allowed = passages.stream().map(Passage::sourceId).toList();
        try {
            ExplanationOutput output = chatClient.prompt()
                    .system(SYSTEM_PROMPT)
                    .user(labeledPrompt(record, flags, passages))
                    .call()
                    .entity(ExplanationOutput.class);
            if (output == null || output.text() == null || output.text().isBlank()) {
                return fallback.explain(record, flags, passages);
            }
            List<String> citations = output.citations() == null ? List.of()
                    : output.citations().stream().filter(allowed::contains).toList();
            if (citations.isEmpty() && !allowed.isEmpty()) {
                citations = List.of(allowed.get(0));
            }
            return new Explanation(output.text().trim(), citations);
        } catch (Exception ex) {
            return fallback.explain(record, flags, passages);
        }
    }

    /**
     * Labeled-line prompt format — one fact per line, labels exactly:
     * Claim / Type / Policy / Flags / Passages / Allowed-Citations.
     */
    static String labeledPrompt(FnolRecord record, List<RuleFlag> flags, List<Passage> passages) {
        StringBuilder sb = new StringBuilder();
        sb.append("Claim: ").append(record.claimId()).append('\n');
        sb.append("Type: ").append(record.claimType()).append('\n');
        sb.append("Policy: ").append(record.policyNumber()).append('\n');
        sb.append("Flags: ").append(flags == null || flags.isEmpty()
                ? "none"
                : flags.stream()
                        .map(f -> f.code() + " " + f.kind().value() + " — " + f.detail())
                        .collect(Collectors.joining("; "))).append('\n');
        sb.append("Passages: ").append(passages == null || passages.isEmpty()
                ? "none"
                : passages.stream()
                        .map(p -> "[" + p.sourceId() + "] " + p.title())
                        .collect(Collectors.joining("; "))).append('\n');
        sb.append("Allowed-Citations: ").append(passages == null || passages.isEmpty()
                ? "none"
                : passages.stream().map(Passage::sourceId).collect(Collectors.joining(", ")));
        return sb.toString();
    }
}

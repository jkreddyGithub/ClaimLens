package com.claimlens.ai;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic, fully offline {@link ChatModel} used by the default "stub"
 * profile. It never calls a network or a real model: it parses the labeled
 * case lines produced by {@link SpringAiExplainerAdapter} ("Claim:",
 * "Type:", "Policy:", "Flags:", "Passages:", "Allowed-Citations:") and
 * composes an explanation from those facts alone — the same composition
 * the core deterministic explainer produces.
 *
 * <p>When the prompt carries a structured-output format instruction (the
 * {@code BeanOutputConverter} text appended by {@code ChatClient.entity(...)}
 * mentions JSON), the stub answers with a JSON object matching
 * {@link ExplanationOutput}; otherwise it answers with plain text. Either
 * way the output is a pure function of the prompt, so evals are reproducible.
 */
public final class StubChatModel implements ChatModel {

    @Override
    public ChatResponse call(Prompt prompt) {
        String userText = lastUserText(prompt);
        Map<String, String> f = parseLabeled(userText);
        String text = composeText(f);
        String out = userText.contains("JSON") ? toJson(text, citations(f)) : text;
        return new ChatResponse(List.of(new Generation(new AssistantMessage(out))));
    }

    @Override
    public ChatOptions getDefaultOptions() {
        return ChatOptions.builder().build();
    }

    private static String lastUserText(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        for (int i = messages.size() - 1; i >= 0; i--) {
            Message m = messages.get(i);
            if (m.getMessageType() == MessageType.USER) {
                return m.getText() == null ? "" : m.getText();
            }
        }
        return prompt.getContents() == null ? "" : prompt.getContents();
    }

    private static Map<String, String> parseLabeled(String text) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String line : text.split("\\R")) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                String key = line.substring(0, colon).trim();
                String value = line.substring(colon + 1).trim();
                if (!value.isEmpty()) {
                    fields.putIfAbsent(key, value);
                }
            }
        }
        return fields;
    }

    private static String composeText(Map<String, String> f) {
        String flags = f.getOrDefault("Flags", "none");
        String body;
        if (flags.equalsIgnoreCase("none")) {
            body = "No coverage flags were raised: the policy is active, the "
                    + "incident is inside the policy period, the claim was "
                    + "reported on time, no injury is reported, the estimate is "
                    + "above the deductible and within the limit, and no fraud "
                    + "indicators are present.";
        } else {
            body = "Flags raised: " + flags + ".";
        }
        String guide = "";
        String[] first = firstPassage(f.getOrDefault("Passages", "none"));
        if (first != null) {
            guide = " Per the coverage guide [" + first[0] + "] (" + first[1]
                    + "): this routing follows the guide's handling for this situation.";
        }
        return "Claim " + f.getOrDefault("Claim", "?") + " (" + f.getOrDefault("Type", "?")
                + ") on policy " + f.getOrDefault("Policy", "?") + ": " + body + guide;
    }

    /** First "[id] title" entry of the Passages line, or null when none. */
    private static String[] firstPassage(String passages) {
        if (passages == null || passages.equalsIgnoreCase("none") || !passages.startsWith("[")) {
            return null;
        }
        int close = passages.indexOf(']');
        if (close < 0) {
            return null;
        }
        String id = passages.substring(1, close).trim();
        String rest = passages.substring(close + 1).trim();
        int semi = rest.indexOf(';');
        String title = (semi >= 0 ? rest.substring(0, semi) : rest).trim();
        return new String[]{id, title};
    }

    private static List<String> citations(Map<String, String> f) {
        String allowed = f.getOrDefault("Allowed-Citations", "none");
        List<String> out = new ArrayList<>();
        if (!allowed.equalsIgnoreCase("none")) {
            for (String token : allowed.split(",")) {
                String t = token.trim();
                if (!t.isEmpty()) {
                    out.add(t);
                }
            }
        }
        return out;
    }

    private static String toJson(String text, List<String> citations) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"text\": \"").append(jsonEscape(text)).append("\", \"citations\": [");
        for (int i = 0; i < citations.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append('"').append(jsonEscape(citations.get(i))).append('"');
        }
        sb.append("]}");
        return sb.toString();
    }

    private static String jsonEscape(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "'")
                .replace("\n", " ")
                .replace("\r", " ")
                .trim();
    }
}

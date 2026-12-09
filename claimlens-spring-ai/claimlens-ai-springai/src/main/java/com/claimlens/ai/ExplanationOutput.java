package com.claimlens.ai;

import java.util.List;

/**
 * Structured output of the explanation call. Spring AI's
 * {@code BeanOutputConverter} turns this record into the format instruction
 * sent to the model and parses the JSON answer back. Citations in the
 * output are filtered to the retrieved passages by
 * {@link SpringAiExplainerAdapter} before they can reach a claim.
 */
public record ExplanationOutput(String text, List<String> citations) {
}

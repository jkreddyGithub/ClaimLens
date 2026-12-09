package com.claimlens.evals;

import com.claimlens.ai.SpringAiExplainerAdapter;
import com.claimlens.ai.StubChatModel;
import com.claimlens.core.adapter.DataPack;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.port.ExplainerPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Spring AI path eval: the golden dataset run with explanations produced
 * through the Spring AI ChatClient (stub provider, guardrail advisor on)
 * must produce the identical dispositions as the deterministic path —
 * the provider never touches the decision path (Constitution Principle 1).
 */
class SpringAiPathEvalTest {

    @Test
    void goldenThroughSpringAiStubMatchesKnownOutcomes() throws Exception {
        ChatClient client = ChatClient.builder(new StubChatModel())
                .defaultAdvisors(new com.claimlens.ai.GuardrailAdvisor())
                .build();
        ExplainerPort explainer = new SpringAiExplainerAdapter(client, "stub");
        var service = EvalHarness.newService(explainer);

        ObjectMapper mapper = new ObjectMapper();
        JsonNode golden = mapper.readTree(DataPack.goldenJson());
        Map<String, String> expected = new LinkedHashMap<>();
        golden.get("expected").fields().forEachRemaining(
                e -> expected.put(e.getKey(), e.getValue().asText()));

        service.startRun(DataPack.goldenJson(), "eval-springai");
        List<ClaimCase> cases = service.claimsForRun("eval-springai");
        assertEquals(15, cases.size());
        for (ClaimCase c : cases) {
            assertEquals(expected.get(c.record().claimId()), c.disposition().name(),
                    "disposition mismatch for " + c.record().claimId());
            assertFalse(c.citations().isEmpty(),
                    "no citations for " + c.record().claimId());
        }
    }
}

package com.claimlens.core.adapter;

import com.claimlens.core.domain.Policy;
import com.claimlens.core.port.PolicyStorePort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/** In-memory {@link PolicyStorePort} over the synthetic policy pack. */
public final class InMemoryPolicyStore implements PolicyStorePort {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Map<String, Policy> policies;

    public InMemoryPolicyStore(Map<String, Policy> policies) {
        this.policies = new LinkedHashMap<>(policies);
    }

    @Override
    public Policy getPolicy(String policyNumber) {
        return policies.get(policyNumber);
    }

    /** Parse the {@code {"policies":[...]}} pack format shared with the Python edition. */
    public static InMemoryPolicyStore fromJson(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            Map<String, Policy> map = new LinkedHashMap<>();
            for (JsonNode p : root.get("policies")) {
                Policy policy = new Policy(
                        p.get("policy_number").asText(),
                        p.get("status").asText(),
                        p.get("period_start").asText(),
                        p.get("period_end").asText(),
                        p.get("deductible").asDouble(),
                        p.get("limit").asDouble(),
                        p.hasNonNull("holder_name") ? p.get("holder_name").asText() : "");
                map.put(policy.policyNumber(), policy);
            }
            return new InMemoryPolicyStore(map);
        } catch (Exception e) {
            throw new IllegalArgumentException("Cannot parse policies pack", e);
        }
    }
}
